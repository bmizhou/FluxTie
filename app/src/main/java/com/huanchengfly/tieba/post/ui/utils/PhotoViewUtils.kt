package com.huanchengfly.tieba.post.ui.utils

import com.huanchengfly.tieba.post.api.models.protos.Media
import com.huanchengfly.tieba.post.api.models.protos.Post
import com.huanchengfly.tieba.post.api.models.protos.ThreadInfo
import com.huanchengfly.tieba.post.models.LoadPicPageData
import com.huanchengfly.tieba.post.models.PhotoViewData
import com.huanchengfly.tieba.post.models.PicItem
import com.huanchengfly.tieba.post.ui.common.MemeContentRender
import com.huanchengfly.tieba.post.ui.common.PbContentRender
import com.huanchengfly.tieba.post.ui.common.PicContentRender
import com.huanchengfly.tieba.post.utils.ImageUtil
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList

fun getPhotoViewData(
    post: Post,
    picId: String,
    picUrl: String,
    originUrl: String,
    showOriginBtn: Boolean,
    originSize: Int,
    seeLz: Boolean = false,
    width: Int = 0,
    height: Int = 0,
): PhotoViewData? {
    if (post.from_forum == null) return null
    return PhotoViewData(
        data = LoadPicPageData(
            forumId = post.from_forum.id,
            forumName = post.from_forum.name,
            threadId = post.tid,
            postId = post.id,
            objType = "pb",
            picId = picId,
            picIndex = 1,
            seeLz = seeLz,
            originUrl = originUrl,
        ),
        picItems = persistentListOf(
            PicItem(
                picId = picId,
                picIndex = 1,
                url = picUrl,
                originUrl = originUrl,
                showOriginBtn = showOriginBtn,
                originSize = originSize,
                postId = post.id,
                width = width,
                height = height,
                floor = post.floor,
            )
        )
    )
}

fun getPhotoViewData(
    threadInfo: ThreadInfo,
    index: Int
): PhotoViewData {
    return getPhotoViewData(
        medias = threadInfo.media,
        forumId = threadInfo.forumId,
        forumName = threadInfo.forumName,
        threadId = threadInfo.threadId,
        index = index
    )
}

fun getPhotoViewData(
    medias: List<Media>,
    forumId: Long,
    forumName: String,
    threadId: Long,
    index: Int
): PhotoViewData {
    val media = medias[index]
    return PhotoViewData(
        data = LoadPicPageData(
            forumId = forumId,
            forumName = forumName,
            threadId = threadId,
            postId = media.postId,
            seeLz = false,
            objType = "index",
            picId = ImageUtil.getPicId(media.originPic),
            picIndex = index + 1,
            originUrl = media.originPic
        ),
        picItems = medias.mapIndexed { mediaIndex, mediaItem ->
            PicItem(
                picId = ImageUtil.getPicId(mediaItem.originPic),
                picIndex = mediaIndex + 1,
                url = mediaItem.bigPic,
                originUrl = mediaItem.originPic,
                showOriginBtn = mediaItem.showOriginalBtn == 1,
                originSize = mediaItem.originSize,
                postId = mediaItem.postId,
                width = mediaItem.width,
                height = mediaItem.height,
            )
        }.toImmutableList(),
        index = index
    )
}

/**
 * 为楼中楼内容中的图片与表情包绑定本地定长 [PhotoViewData]（data = null），
 * 支持直接点击进入 PhotoViewActivity 放大查看、保存及同条楼中楼多图左右滑动。
 */
fun attachSubPostPhotoViewData(
    renders: ImmutableList<PbContentRender>,
    postId: Long? = null,
): ImmutableList<PbContentRender> {
    val picItems = mutableListOf<PicItem>()
    renders.forEach { render ->
        when (render) {
            is PicContentRender -> {
                val origin = render.originUrl.ifBlank { render.picUrl }
                picItems.add(
                    PicItem(
                        picId = render.picId.ifBlank { ImageUtil.getPicId(origin) },
                        picIndex = picItems.size + 1,
                        url = render.picUrl.ifBlank { origin },
                        originUrl = origin,
                        showOriginBtn = render.showOriginBtn,
                        originSize = render.originSize,
                        postId = postId,
                        width = render.width,
                        height = render.height,
                    )
                )
            }

            is MemeContentRender -> {
                picItems.add(
                    PicItem(
                        picId = render.picId.takeIf { it > 0L }?.toString()
                            ?: ImageUtil.getPicId(render.picUrl),
                        picIndex = picItems.size + 1,
                        url = render.picUrl,
                        originUrl = render.picUrl,
                        showOriginBtn = false,
                        originSize = 0,
                        postId = postId,
                        width = render.width,
                        height = render.height,
                    )
                )
            }
        }
    }
    if (picItems.isEmpty()) return renders
    val immutableItems = picItems.toImmutableList()
    var mediaIndex = 0
    return renders.map { render ->
        when (render) {
            is PicContentRender -> {
                val idx = mediaIndex++
                render.copy(
                    photoViewData = PhotoViewData(
                        data = null,
                        picItems = immutableItems,
                        index = idx,
                    )
                )
            }

            is MemeContentRender -> {
                val idx = mediaIndex++
                render.copy(
                    photoViewData = PhotoViewData(
                        data = null,
                        picItems = immutableItems,
                        index = idx,
                    )
                )
            }

            else -> render
        }
    }.toImmutableList()
}