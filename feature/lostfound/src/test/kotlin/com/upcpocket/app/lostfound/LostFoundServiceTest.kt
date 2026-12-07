package com.upcpocket.app.lostfound

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.upcpocket.app.lostfound.data.LostFoundDatabase
import com.upcpocket.app.lostfound.data.LostFoundImageStore
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [31], application = Application::class)
class LostFoundServiceTest {

    private lateinit var db: LostFoundDatabase
    private lateinit var tempDir: File
    private lateinit var imageStore: LostFoundImageStore
    private lateinit var service: LostFoundService

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        db = Room.inMemoryDatabaseBuilder(context, LostFoundDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        tempDir = File(context.cacheDir, "lostfound-test-${System.nanoTime()}").apply { mkdirs() }
        imageStore = LostFoundImageStore(
            directory = tempDir,
            contentResolver = context.contentResolver,
        )
        service = LostFoundService(
            daoProvider = { db.postDao() },
            imageStoreProvider = { imageStore },
            nowMillis = { 1_700_000_000_000L },
        )
    }

    @After
    fun tearDown() {
        db.close()
        tempDir.deleteRecursively()
    }

    @Test
    fun `createPost persists text and independent contact and supports like status and delete`() = runTest {
        val result = service.createPost(
            input = NewLostFoundPostInput(
                type = LostFoundType.LOST,
                title = "丢失蓝色耳机盒",
                description = "昨晚在图书馆三楼自习室遗失",
                campus = LostFoundCampus.TANGDAOWAN,
                location = "图书馆三楼",
                authorNickname = "小石子测试",
                contact = LostFoundContact(
                    type = LostFoundContactType.QQ,
                    value = "123456789",
                    note = "请备注耳机",
                ),
            ),
            imageUris = emptyList(),
        )
        assertTrue(result.isSuccess)
        val created = result.getOrThrow()

        val all = service.posts.first()
        assertEquals(1, all.size)
        assertEquals("丢失蓝色耳机盒", all.first().title)
        assertEquals(LostFoundContactType.QQ, all.first().contact.type)
        assertEquals("123456789", all.first().contact.value)
        assertEquals("请备注耳机", all.first().contact.note)
        assertEquals("小石子测试", service.lastAuthorNickname.value)

        service.toggleLike(created.id)
        val liked = service.observePost(created.id).first()!!
        assertTrue(liked.isLiked)
        assertEquals(1, liked.likeCount)

        service.setStatus(created.id, LostFoundStatus.RESOLVED)
        val resolved = service.observePost(created.id).first()!!
        assertEquals(LostFoundStatus.RESOLVED, resolved.status)

        service.deletePost(created.id)
        assertNull(service.observePost(created.id).first())
        assertTrue(service.posts.first().isEmpty())
    }

    @Test
    fun `createPost saves local image file and deletePost cleans it up`() = runTest {
        val sourceFile = File(tempDir, "source_sample.png")
        val bmp = Bitmap.createBitmap(120, 160, Bitmap.Config.ARGB_8888)
        FileOutputStream(sourceFile).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bmp.recycle()

        val result = service.createPost(
            input = NewLostFoundPostInput(
                type = LostFoundType.FOUND,
                title = "捡到一串钥匙",
                description = "已交至门卫处",
                campus = LostFoundCampus.GUZHENKOU,
                location = "古镇口东门",
                authorNickname = "热心同学",
                contact = LostFoundContact(LostFoundContactType.PHONE, "13800138000"),
            ),
            imageUris = listOf(Uri.fromFile(sourceFile)),
        )
        assertTrue(result.isSuccess)
        val post = result.getOrThrow()
        assertEquals(1, post.images.size)

        val savedFile = service.resolveImageFile(post.images.first().fileName)
        assertNotNull(savedFile)
        assertTrue(savedFile!!.exists())

        service.deletePost(post.id)
        assertFalse(savedFile.exists())
    }

    @Test
    fun `createPost rejects blank title or blank contact`() = runTest {
        val noTitle = service.createPost(
            input = NewLostFoundPostInput(
                type = LostFoundType.LOST,
                title = "  ",
                description = "",
                campus = LostFoundCampus.TANGDAOWAN,
                location = "",
                authorNickname = "",
                contact = LostFoundContact(LostFoundContactType.WECHAT, "wx123"),
            ),
            imageUris = emptyList(),
        )
        assertTrue(noTitle.isFailure)

        val noContact = service.createPost(
            input = NewLostFoundPostInput(
                type = LostFoundType.LOST,
                title = "丢失水杯",
                description = "",
                campus = LostFoundCampus.TANGDAOWAN,
                location = "",
                authorNickname = "",
                contact = LostFoundContact(LostFoundContactType.WECHAT, "  "),
            ),
            imageUris = emptyList(),
        )
        assertTrue(noContact.isFailure)
    }
}
