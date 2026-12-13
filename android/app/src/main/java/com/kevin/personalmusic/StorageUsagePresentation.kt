package com.kevin.personalmusic

data class StorageUsageSnapshot(
    val attributedBytes: Long,
    val limitBytes: Long?,
    val remainingBytes: Long?,
) {
    val unlimited: Boolean get() = limitBytes == null
}

object StorageUsagePresentation {
    fun summary(usage: StorageUsageSnapshot): String = if (usage.unlimited) {
        "${AndroidUi.bytes(usage.attributedBytes)} contributed · no individual limit"
    } else {
        "${AndroidUi.bytes(usage.attributedBytes)} of ${AndroidUi.bytes(usage.limitBytes!!)} · ${AndroidUi.bytes(usage.remainingBytes ?: 0)} remaining"
    }
}
