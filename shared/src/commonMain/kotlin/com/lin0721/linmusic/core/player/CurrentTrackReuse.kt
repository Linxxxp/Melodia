package com.lin0721.linmusic.core.player

// 点击的曲目与播放器已加载的曲目是同一首时可直接复用，不重新取链、不重置进度。
// loadedItem 为切换队列前的当前队列项，用于按「平台 + 曲目标识」区分同数字 ID 的不同平台歌曲
fun canReuseLoadedTrack(
    loadedMediaId: String?,
    loadedItem: QueueItem?,
    isLoaded: Boolean,
    isPendingSwitch: Boolean,
    target: QueueItem?,
    playContext: String?,
    startPositionMs: Long,
    // 点击队列页当前曲目时私人FM也要复用已加载音轨，只切换播放/暂停而不重新取链重置进度；
    // 替换队列等流程保持默认 false，继续走完整取链流程
    allowPersonalFm: Boolean = false
): Boolean {
    if (!isLoaded || isPendingSwitch || target == null || loadedItem == null) return false
    if (!allowPersonalFm && playContext == PlaybackController.CONTEXT_PERSONAL_FM) return false
    // 播客从节目页带记忆进度点击正在播的同一期时应直接复用，避免重载回退进度
    if (startPositionMs > 0L && playContext != PlaybackController.CONTEXT_PODCAST) return false
    if (loadedMediaId == null || loadedMediaId != target.songId.toString()) return false
    return loadedItem.songId.toString() == loadedMediaId &&
        loadedItem.effectiveTrackId == target.effectiveTrackId
}

// 点击的曲目正是尚在取链的待播曲目，此时再次点击只需暂停，不重新拉取
fun isSamePendingTrack(
    isPendingSwitch: Boolean,
    pendingItem: QueueItem?,
    target: QueueItem?,
    playContext: String?,
    startPositionMs: Long,
    // 同 canReuseLoadedTrack：当前曲目重复点击场景允许私人FM暂停/恢复
    allowPersonalFm: Boolean = false
): Boolean {
    if (!isPendingSwitch || pendingItem == null || target == null) return false
    if (!allowPersonalFm && playContext == PlaybackController.CONTEXT_PERSONAL_FM) return false
    if (startPositionMs > 0L && playContext != PlaybackController.CONTEXT_PODCAST) return false
    return pendingItem.songId == target.songId && pendingItem.effectiveTrackId == target.effectiveTrackId
}
