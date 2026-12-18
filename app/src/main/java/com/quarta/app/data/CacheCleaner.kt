package com.quarta.app.data

import android.content.Context
import java.io.File

object CacheCleaner {
    fun sizeBytes(context: Context): Long =
        listOfNotNull(context.cacheDir, context.externalCacheDir).sumOf(::directorySize)

    fun clear(context: Context): Long {
        val before = sizeBytes(context)
        listOfNotNull(context.cacheDir, context.externalCacheDir).forEach(::deleteChildren)
        return before
    }

    private fun directorySize(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        return file.listFiles()?.sumOf(::directorySize) ?: 0L
    }

    private fun deleteChildren(directory: File) {
        directory.listFiles()?.forEach { child ->
            if (child.isDirectory) child.deleteRecursively() else child.delete()
        }
    }

    fun format(bytes: Long): String = when {
        bytes < 1024 -> "$bytes Б"
        bytes < 1024 * 1024 -> "%.1f КБ".format(bytes / 1024f)
        bytes < 1024L * 1024L * 1024L -> "%.1f МБ".format(bytes / (1024f * 1024f))
        else -> "%.2f ГБ".format(bytes / (1024f * 1024f * 1024f))
    }
}
