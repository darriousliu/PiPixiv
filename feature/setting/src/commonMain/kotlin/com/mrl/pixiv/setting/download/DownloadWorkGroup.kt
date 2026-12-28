package com.mrl.pixiv.setting.download

import androidx.compose.runtime.Immutable
import com.mrl.pixiv.common.datasource.local.entity.DownloadEntity
import com.mrl.pixiv.common.datasource.local.entity.DownloadStatus
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

/** 下载管理页按作品聚合后的状态。 */
enum class DownloadGroupStatus {
    /** 组内存在进行中或排队中的页面（展示时优先体现进行中）。 */
    RUNNING,

    /** 无进行中/排队中页面，同时存在成功与失败页面。 */
    PARTIAL_FAILED,

    /** 无进行中/排队中页面，组内页面全部失败。 */
    FAILED,

    /** 组内全部已入队页面均下载成功。 */
    COMPLETED,
}

/** 下载管理页按作品 ID 聚合的展示模型。 */
@Immutable
data class DownloadWorkGroup(
    val illustId: Long,
    val title: String,
    val userId: Long,
    val userName: String,
    val coverThumbnailUrl: String,
    val latestCreateTime: Long,
    val items: ImmutableList<DownloadEntity>,
    val status: DownloadGroupStatus,
    val completedCount: Int,
    val failedCount: Int,
    val activeCount: Int,
    val aggregateProgress: Float,
)

/** 将平铺的下载记录按作品 ID 聚合，按最新创建时间降序、同毫秒按作品 ID 降序稳定排序。 */
internal fun groupDownloadsByIllust(downloads: List<DownloadEntity>): List<DownloadWorkGroup> {
    if (downloads.isEmpty()) return emptyList()
    return downloads
        .groupBy { it.illustId }
        .map { [illustId, entries] ->
            val sortedItems = entries.sortedBy { it.index }
            val representative = sortedItems.first()
            var completedCount = 0
            var failedCount = 0
            var activeCount = 0
            var progressSum = 0f
            var latestCreateTime = Long.MIN_VALUE

            for (item in sortedItems) {
                if (item.createTime > latestCreateTime) {
                    latestCreateTime = item.createTime
                }
                when (item.status) {
                    DownloadStatus.SUCCESS.value -> {
                        completedCount++
                        progressSum += 1f
                    }

                    DownloadStatus.RUNNING.value -> {
                        activeCount++
                        progressSum += item.progress.coerceIn(0f, 1f)
                    }

                    DownloadStatus.PENDING.value -> {
                        activeCount++
                    }

                    DownloadStatus.FAILED.value -> {
                        failedCount++
                    }
                }
            }

            val groupStatus = when {
                activeCount > 0 -> DownloadGroupStatus.RUNNING
                failedCount > 0 && completedCount > 0 -> DownloadGroupStatus.PARTIAL_FAILED
                failedCount > 0 -> DownloadGroupStatus.FAILED
                else -> DownloadGroupStatus.COMPLETED
            }
            val aggregateProgress = (progressSum / sortedItems.size.toFloat()).coerceIn(0f, 1f)

            DownloadWorkGroup(
                illustId = illustId,
                title = representative.title,
                userId = representative.userId,
                userName = representative.userName,
                coverThumbnailUrl = representative.thumbnailUrl,
                latestCreateTime = latestCreateTime,
                items = sortedItems.toImmutableList(),
                status = groupStatus,
                completedCount = completedCount,
                failedCount = failedCount,
                activeCount = activeCount,
                aggregateProgress = aggregateProgress,
            )
        }
        .sortedWith(
            compareByDescending<DownloadWorkGroup> { it.latestCreateTime }
                .thenByDescending { it.illustId },
        )
}

/**
 * 按筛选 Tab 过滤聚合后的作品分组：
 * - 全部：保留全部；
 * - 已完成：仅保留全部成功分组；
 * - 失败：保留存在任意失败页的分组（允许与进行中重叠）；
 * - 进行中：保留存在进行中或排队中页面的分组。
 */
internal fun filterDownloadGroups(
    groups: List<DownloadWorkGroup>,
    filterStatus: Int,
): List<DownloadWorkGroup> = when (filterStatus) {
    DownloadState.FILTER_ALL -> groups
    DownloadStatus.SUCCESS.value -> groups.filter { it.status == DownloadGroupStatus.COMPLETED }
    DownloadStatus.FAILED.value -> groups.filter { it.failedCount > 0 }
    DownloadStatus.RUNNING.value -> groups.filter { it.activeCount > 0 }
    else -> groups
}

/** 一步完成按作品聚合与按状态 Tab 过滤，便于纯函数单元测试与预览复用。 */
internal fun groupAndFilterDownloads(
    downloads: List<DownloadEntity>,
    filterStatus: Int,
): List<DownloadWorkGroup> = filterDownloadGroups(groupDownloadsByIllust(downloads), filterStatus)
