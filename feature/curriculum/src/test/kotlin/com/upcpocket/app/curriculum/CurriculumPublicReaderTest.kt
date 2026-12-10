package com.upcpocket.app.curriculum

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CurriculumPublicReaderTest {
    private val reads = mutableListOf<String>()
    private val reader = AssetCurriculumPublicReader(
        CurriculumRepository(
            CurriculumAssetReader { path -> reads.add(path); fixtures.getValue(path) },
            Dispatchers.Unconfined,
            Dispatchers.Unconfined,
        ),
    )

    @Test fun searchUsesOnlySummaryAssetsAndReturnsMatchedCohort() = runTest {
        val result = reader.search("TEST1", "2024")
        assertEquals(1, result.totalMatched)
        val major = result.matches.single()
        assertEquals("2024-demo-plan", major.majorId)
        assertEquals("示例学院", major.collegeName)
        assertEquals("120", major.graduationMinCredits)
        assertEquals(3, major.courseCount)
        assertEquals(listOf("curriculum/index.json", "curriculum/list.json"), reads)
        assertTrue(reader.search("示例学院", "2023").matches.isEmpty())
        assertEquals(1, reader.search("示例学院").totalMatched)
    }

    @Test fun semesterAliasesIncludeRawFallbackAndCombineWithFilters() = runTest {
        val majorId = "2024-demo-plan"
        for (semester in listOf("3", "第3学期", "大二上")) {
            val result = requireNotNull(reader.plan(majorId, CurriculumPlanFilter(semester = semester)))
            assertEquals(listOf("示例基础", "示例实训"), result.courses.map { it.courseName })
            assertEquals(2, result.totalMatched)
            assertTrue(result.courses.last().needsReview)
            assertTrue(result.overview.disclaimer.contains("学分认定"))
        }
        val filtered = requireNotNull(reader.plan(majorId, CurriculumPlanFilter(
            cohort = "2024", semester = "大二上", requiredOnly = true, direction = "方向甲", courseQuery = "TES",
        )))
        assertEquals("TEST001", filtered.courses.single().courseCode)
        assertTrue(filtered.courses.single().isCore)
        assertNull(reader.plan(majorId, CurriculumPlanFilter(cohort = "2023")))
        assertFalse(CurriculumPlanFilter.supportsSemester("第三季度"))
    }

    private companion object {
        val fixtures = mapOf(
            "curriculum/index.json" to """{
                "schemaVersion":2,"dataVersion":"example","checkedOn":"2026-01-01","disclaimer":"示例","sources":[],
                "courseCatalogFile":"catalog.json",
                "cohorts":[{"cohort":"2024","label":"2024级","coverageType":"full","coverageNote":"",
                    "colleges":[{"collegeId":"demo","collegeName":"示例学院","shardFile":"list.json","majorCount":1}]}]
            }""",
            "curriculum/list.json" to """{
                "cohort":"2024","collegeId":"demo","collegeName":"示例学院","majors":[{
                    "majorId":"2024-demo-plan","majorCode":"TEST1","majorName":"示例专业","programType":"本科",
                    "graduationMinCredits":"120","verificationStatus":"verified","sourceId":"example","pdfPage":1,
                    "detailRef":"details/demo.json","detailStatus":"partial","courseCount":3
                }]
            }""",
            "curriculum/catalog.json" to """{"courses":{"TEST001":["示例基础"],"TEST002":["示例选修"]}}""",
            "curriculum/details/demo.json" to """{
                "cohort":"2024","collegeId":"demo","majors":[{
                    "id":"2024-demo-plan","si":"example","sp":1,"ep":2,"ds":"partial",
                    "dir":[{"c":"a","n":"方向甲"}],
                    "cg":[{"i":"core","ti":"示例课程","sc":"major","cat":"major","c":[
                        {"i":"one","c":"TEST001","cr":"2","s":["3"],"co":true,"d":["a"]},
                        {"i":"two","no":"示例实训","sr":"第3学期","r":false,"nr":true},
                        {"i":"three","c":"TEST002","cr":"2","s":["4"],"r":false}
                    ]}]
                }]
            }""",
        )
    }
}
