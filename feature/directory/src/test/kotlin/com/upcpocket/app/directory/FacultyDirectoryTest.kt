package com.upcpocket.app.directory

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class FacultyDirectoryTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun assetsRoot(): File {
        val candidates = listOf(
            File("src/main/assets"),
            File("feature/directory/src/main/assets"),
        )
        return candidates.firstOrNull { File(it, "faculty/index.json").exists() }
            ?: error("Cannot locate feature/directory/src/main/assets from ${File(".").absolutePath}")
    }

    private fun assetReader(): DirectoryAssetReader {
        val root = assetsRoot()
        return DirectoryAssetReader { rel ->
            File(root, rel).readText(Charsets.UTF_8)
        }
    }

    @Test
    fun realFacultyAssetsAreSchemaValidAndContainZeroPrivateContacts() = runTest {
        val repo = FacultyRepository(assetReader())
        val index = repo.loadIndex()
        assertEquals(1, index.schemaVersion)
        assertTrue(index.colleges.size >= 14)

        val mobileRegex = Regex("(?<!\\d)1[3-9]\\d{9}(?!\\d)")
        val emailRegex = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
        val seenIds = mutableSetOf<String>()
        var sumIndexed = 0

        for (college in index.colleges) {
            assertTrue(
                "Invalid officialRosterUrl for ${college.collegeId}: ${college.officialRosterUrl}",
                isAllowedUpcHttpsUrl(college.officialRosterUrl),
            )
            if (college.status == FacultyCoverageStatus.LINK_ONLY) {
                assertEquals(0, college.count)
                continue
            }
            assertEquals(FacultyCoverageStatus.INDEXED, college.status)
            val shardFile = requireNotNull(college.shardFile)
            val rawShard = File(assetsRoot(), "faculty/$shardFile").readText(Charsets.UTF_8)
            assertFalse("Mobile number pattern in $shardFile", mobileRegex.containsMatchIn(rawShard))
            assertFalse("Email pattern in $shardFile", emailRegex.containsMatchIn(rawShard))
            assertFalse("Unexpected key 'phone' in $shardFile", rawShard.contains("\"phone\""))
            assertFalse("Unexpected key 'email' in $shardFile", rawShard.contains("\"email\""))
            assertFalse("Unexpected key 'mobile' in $shardFile", rawShard.contains("\"mobile\""))

            val shard = repo.loadCollege(college)
            assertEquals(college.collegeId, shard.collegeId)
            assertEquals(college.count, shard.faculty.size)
            sumIndexed += shard.faculty.size

            for (member in shard.faculty) {
                assertTrue("Duplicate facultyId: ${member.facultyId}", seenIds.add(member.facultyId))
                assertTrue(member.name.isNotBlank())
                assertTrue(member.pinyin.isNotBlank())
                assertTrue(member.initials.isNotBlank())
                member.officialProfileUrl?.let { url ->
                    assertTrue(
                        "Invalid profileUrl for ${member.facultyId}: $url",
                        isAllowedUpcHttpsUrl(url),
                    )
                }
            }
        }
        assertEquals(index.totalCount, sumIndexed)
    }

    @Test
    fun searchRanksExactPrefixPinyinAndDisambiguatesHomonyms() = runTest {
        val collegeA = FacultyCollegeEntry(
            collegeId = "colA",
            collegeName = "地球科学与技术学院",
            shortName = "地学院",
            officialRosterUrl = "https://geori.upc.edu.cn/10927/list.htm",
            shardFile = "colA.json",
            count = 3,
            coverageStatus = "indexed",
        )
        val collegeB = FacultyCollegeEntry(
            collegeId = "colB",
            collegeName = "理学院",
            shortName = "理学院",
            officialRosterUrl = "https://sci.upc.edu.cn/6762/list.htm",
            shardFile = "colB.json",
            count = 1,
            coverageStatus = "indexed",
        )
        val json = Json { ignoreUnknownKeys = true }
        val shardA = FacultyCollegeShard(
            collegeId = "colA",
            checkedOn = "2026-12-02",
            rosterSourceUrl = collegeA.officialRosterUrl,
            faculty = listOf(
                FacultyMember("a-1", "王涛", "地质系", "教授", "wangtao", "wt", "https://geori.upc.edu.cn/1.htm"),
                FacultyMember("a-2", "王涛宇", "资源系", "副教授", "wangtaoyu", "wty", "https://geori.upc.edu.cn/2.htm"),
                FacultyMember("a-3", "李明", "地球物理系", "讲师", "liming", "lm", null),
            ),
        )
        val shardB = FacultyCollegeShard(
            collegeId = "colB",
            checkedOn = "2026-12-02",
            rosterSourceUrl = collegeB.officialRosterUrl,
            faculty = listOf(
                FacultyMember("b-1", "王涛", "应用数学系", "教授", "wangtao", "wt", "https://sci.upc.edu.cn/1.htm"),
            ),
        )
        val idx = FacultyIndex(
            schemaVersion = 1,
            dataVersion = "2026.12.02",
            checkedOn = "2026-12-02",
            sourceNote = "仅收录官方公开名录",
            totalCount = 4,
            colleges = listOf(collegeA, collegeB),
        )
        val files = mapOf(
            "faculty/index.json" to json.encodeToString(FacultyIndex.serializer(), idx),
            "faculty/colA.json" to json.encodeToString(FacultyCollegeShard.serializer(), shardA),
            "faculty/colB.json" to json.encodeToString(FacultyCollegeShard.serializer(), shardB),
        )
        val repo = FacultyRepository(assetReader = { path -> files[path] ?: throw IOException("404: $path") })

        val byName = repo.search("王涛")
        assertEquals(3, byName.size)
        // Two exact homonyms rank above prefix match "王涛宇"
        assertEquals("王涛", byName[0].member.name)
        assertEquals("王涛", byName[1].member.name)
        assertEquals("王涛宇", byName[2].member.name)
        assertEquals(setOf("地球科学与技术学院", "理学院"), setOf(byName[0].college.collegeName, byName[1].college.collegeName))

        val byInitials = repo.search("lm")
        assertEquals(1, byInitials.size)
        assertEquals("李明", byInitials.first().member.name)
    }

    @Test
    fun facultyAssetsAreLazyLoadedOnlyWhenSwitchingToFacultyTab() {
        val readPaths = CopyOnWriteArrayList<String>()
        val realReader = assetReader()
        val trackingRepo = FacultyRepository(
            assetReader = { path ->
                readPaths += path
                realReader.readText(path)
            },
            ioDispatcher = Dispatchers.Unconfined,
            searchDispatcher = Dispatchers.Unconfined,
        )
        val officeData = DirectoryData.parse(
            File(assetsRoot(), "campus_directory.json").readText(Charsets.UTF_8),
        )

        composeRule.setContent {
            MaterialTheme {
                DirectoryScreen(
                    data = officeData,
                    initialCampus = null,
                    onBack = {},
                    onOpenMap = null,
                    facultyRepository = trackingRepo,
                )
            }
        }

        composeRule.onNodeWithText("办公单位").assertIsDisplayed()
        composeRule.onNodeWithText("学院").assertIsDisplayed()
        // Zero faculty/* asset reads before switching tab
        assertTrue("Expected zero faculty reads on office tab, got $readPaths", readPaths.isEmpty())

        composeRule.onNodeWithText("教师名录").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000) {
            readPaths.contains("faculty/index.json")
        }
        composeRule.waitForIdle()
        assertTrue("Expected faculty/index.json in $readPaths", readPaths.any { it == "faculty/index.json" })
        composeRule.onNodeWithTag("faculty_search_field").assertIsDisplayed()
    }

    @Test
    fun indexLoadFailureShowsRetryButtonAndRecovers() {
        var shouldFail = true
        val realReader = assetReader()
        val flakyRepo = FacultyRepository(
            assetReader = { path ->
                if (shouldFail) throw IOException("simulated failure")
                realReader.readText(path)
            },
        )

        composeRule.setContent {
            MaterialTheme {
                FacultyDirectoryPane(repository = flakyRepo)
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("无法读取学院教师名录索引").assertIsDisplayed()
        shouldFail = false
        composeRule.onNodeWithText("重试").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("faculty_search_field").assertIsDisplayed()
    }
}
