package com.upcpocket.app.lostfound

import android.content.Context
import android.net.Uri
import com.upcpocket.app.lostfound.data.LostFoundDao
import com.upcpocket.app.lostfound.data.LostFoundDatabase
import com.upcpocket.app.lostfound.data.LostFoundImageStore
import com.upcpocket.app.lostfound.data.LostFoundPostEntity
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 小石子失物招领公开能力接口。
 *
 * 严格不包含评论相关方法或字段。
 */
interface LostFoundStore {
    val posts: Flow<List<LostFoundPost>>
    val selectedPostId: StateFlow<String?>
    val lastAuthorNickname: StateFlow<String>

    fun selectPost(postId: String?)
    fun observePost(postId: String): Flow<LostFoundPost?>
    suspend fun createPost(input: NewLostFoundPostInput, imageUris: List<Uri>): Result<LostFoundPost>
    suspend fun toggleLike(postId: String)
    suspend fun setStatus(postId: String, status: LostFoundStatus)
    suspend fun deletePost(postId: String)
    fun resolveImageFile(fileName: String): File?
}

class LostFoundService internal constructor(
    private val daoProvider: () -> LostFoundDao,
    private val imageStoreProvider: () -> LostFoundImageStore,
    private val nicknameReader: () -> String = { DEFAULT_NICKNAME },
    private val nicknameWriter: (String) -> Unit = {},
    private val nowMillis: () -> Long = { System.currentTimeMillis() },
) : LostFoundStore {

    constructor(context: Context) : this(
        daoProvider = { LostFoundDatabase.get(context.applicationContext).postDao() },
        imageStoreProvider = { LostFoundImageStore(context.applicationContext) },
        nicknameReader = {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_NICKNAME, DEFAULT_NICKNAME)
                .orEmpty()
                .ifBlank { DEFAULT_NICKNAME }
        },
        nicknameWriter = { nickname ->
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_NICKNAME, nickname)
                .apply()
        },
    )

    private val dao: LostFoundDao by lazy(daoProvider)
    private val imageStore: LostFoundImageStore by lazy(imageStoreProvider)

    private val _selectedPostId = MutableStateFlow<String?>(null)
    override val selectedPostId: StateFlow<String?> = _selectedPostId.asStateFlow()

    private val _lastAuthorNickname by lazy { MutableStateFlow(nicknameReader()) }
    override val lastAuthorNickname: StateFlow<String>
        get() = _lastAuthorNickname.asStateFlow()

    override val posts: Flow<List<LostFoundPost>>
        get() = dao.observeAll().map { entities -> entities.map { it.toDomain() } }

    override fun selectPost(postId: String?) {
        _selectedPostId.value = postId
    }

    override fun observePost(postId: String): Flow<LostFoundPost?> =
        dao.observeById(postId).map { it?.toDomain() }

    override suspend fun createPost(
        input: NewLostFoundPostInput,
        imageUris: List<Uri>,
    ): Result<LostFoundPost> = runCatching {
        val title = input.title.trim()
        require(title.isNotBlank()) { "请填写标题" }
        val contactValue = input.contact.value.trim()
        require(contactValue.isNotBlank()) { "请填写联系方式" }

        val nickname = input.authorNickname.trim().ifBlank { DEFAULT_NICKNAME }
        val limitedUris = imageUris.take(MAX_IMAGES)
        val savedImages = mutableListOf<LostFoundImage>()
        for (uri in limitedUris) {
            val saved = imageStore.importFromUri(uri)
            if (saved != null) {
                savedImages += saved
            }
        }
        if (limitedUris.isNotEmpty() && savedImages.isEmpty()) {
            error("图片读取失败，请重新选择图片")
        }

        val id = UUID.randomUUID().toString()
        val createdAt = nowMillis()
        val post = LostFoundPost(
            id = id,
            type = input.type,
            title = title,
            description = input.description.trim(),
            campus = input.campus,
            location = input.location.trim(),
            authorNickname = nickname,
            images = savedImages,
            contact = LostFoundContact(
                type = input.contact.type,
                value = contactValue,
                note = input.contact.note.trim(),
            ),
            status = LostFoundStatus.OPEN,
            likeCount = 0,
            isLiked = false,
            createdAtMillis = createdAt,
        )
        try {
            dao.insert(post.toEntity())
        } catch (t: Throwable) {
            imageStore.deleteFiles(savedImages.map { it.fileName })
            throw t
        }
        _lastAuthorNickname.value = nickname
        runCatching { nicknameWriter(nickname) }
        post
    }

    override suspend fun toggleLike(postId: String) {
        val current = dao.getById(postId) ?: return
        val nextLiked = !current.isLiked
        val nextCount = if (nextLiked) current.likeCount + 1 else (current.likeCount - 1).coerceAtLeast(0)
        dao.updateLike(id = postId, liked = nextLiked, likeCount = nextCount)
    }

    override suspend fun setStatus(postId: String, status: LostFoundStatus) {
        dao.updateStatus(id = postId, status = status.name)
    }

    override suspend fun deletePost(postId: String) {
        val current = dao.getById(postId) ?: return
        val images = decodeImages(current.imagesJson)
        dao.deleteById(postId)
        imageStore.deleteFiles(images.map { it.fileName })
        if (_selectedPostId.value == postId) {
            _selectedPostId.value = null
        }
    }

    override fun resolveImageFile(fileName: String): File? = imageStore.resolveFile(fileName)

    companion object {
        const val MAX_IMAGES = 6
        const val DEFAULT_NICKNAME = "小石子同学"
        private const val PREFS_NAME = "lostfound_prefs"
        private const val KEY_NICKNAME = "last_author_nickname"

        private val json = Json { ignoreUnknownKeys = true }

        private fun encodeImages(images: List<LostFoundImage>): String =
            json.encodeToString(images)

        private fun decodeImages(raw: String): List<LostFoundImage> =
            runCatching { json.decodeFromString<List<LostFoundImage>>(raw) }.getOrDefault(emptyList())

        private fun LostFoundPost.toEntity(): LostFoundPostEntity = LostFoundPostEntity(
            id = id,
            type = type.name,
            title = title,
            description = description,
            campus = campus.name,
            location = location,
            authorNickname = authorNickname,
            imagesJson = encodeImages(images),
            contactType = contact.type.name,
            contactValue = contact.value,
            contactNote = contact.note,
            status = status.name,
            likeCount = likeCount,
            isLiked = isLiked,
            createdAtMillis = createdAtMillis,
        )

        private fun LostFoundPostEntity.toDomain(): LostFoundPost = LostFoundPost(
            id = id,
            type = enumValueOrDefault(type, LostFoundType.LOST),
            title = title,
            description = description,
            campus = enumValueOrDefault(campus, LostFoundCampus.TANGDAOWAN),
            location = location,
            authorNickname = authorNickname,
            images = decodeImages(imagesJson),
            contact = LostFoundContact(
                type = enumValueOrDefault(contactType, LostFoundContactType.WECHAT),
                value = contactValue,
                note = contactNote,
            ),
            status = enumValueOrDefault(status, LostFoundStatus.OPEN),
            likeCount = likeCount.coerceAtLeast(0),
            isLiked = isLiked,
            createdAtMillis = createdAtMillis,
        )

        private inline fun <reified T : Enum<T>> enumValueOrDefault(raw: String, default: T): T =
            enumValues<T>().firstOrNull { it.name == raw } ?: default
    }
}
