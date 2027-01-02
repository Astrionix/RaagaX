package com.music.raaga.data.stats

import android.util.Log
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.time.YearMonth

/**
 * The folder of month files [ListeningStats] keeps, and the rules that stop one
 * from being lost: nothing is written in place, and a month that can't be read
 * is moved aside rather than left where the next save would replace it.
 *
 * Does no locking of its own; [ListeningStats] serialises the writes.
 */
internal class BucketStore(private val directory: File) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /** Every month with a file, oldest first. */
    fun months(): List<YearMonth> = files()
        .filter { it.name.endsWith(SUFFIX) }
        .mapNotNull { monthOf(it.name.removeSuffix(SUFFIX)) }
        .sorted()

    /** Months with a copy set aside by [open] that hasn't been readable since. */
    fun setAside(): Set<String> = files()
        .filter { ASIDE in it.name }
        .mapTo(HashSet()) { it.name.substringBefore(ASIDE) }

    /** The month as stored, or null when there is none or it can't be read. */
    fun read(key: String): StoredBucket? {
        val file = file(key)
        if (!file.exists()) return null
        return decode(file)
    }

    /**
     * The month to go on adding to, or null to start an empty one.
     *
     * An unreadable file is set aside first: the caller is about to save over
     * it. Copies set aside earlier are tried again and added back in if they
     * read now, since the failure may have been a passing one (memory, storage)
     * rather than damage.
     */
    fun open(key: String): StoredBucket? {
        var bucket = read(key)
        val file = file(key)
        if (bucket == null && file.exists()) {
            val aside = File(directory, "$key$ASIDE${System.currentTimeMillis()}")
            if (!file.renameTo(aside)) Log.w(TAG, "Could not set aside listening bucket $key")
        }
        files().filter { it.name.startsWith("$key$ASIDE") }.forEach { aside ->
            val recovered = decode(aside)?.takeIf { it.month == key } ?: return@forEach
            val merged = bucket?.let { BucketMath.plus(it, recovered) } ?: recovered
            // Saved before the copy goes, so a failure here loses neither.
            runCatching { write(key, merged) }
                .onSuccess {
                    bucket = merged
                    aside.delete()
                }
                .onFailure { Log.w(TAG, "Could not recover listening bucket $key", it) }
        }
        return bucket
    }

    /** Written aside and renamed, so a kill mid-write leaves the previous month. */
    fun write(key: String, bucket: StoredBucket) {
        directory.mkdirs()
        val temporary = File(directory, "$key$SUFFIX.tmp")
        temporary.writeText(json.encodeToString(StoredBucket.serializer(), bucket))
        swapIn(temporary, file(key))
    }

    /**
     * Replaces the whole folder with [buckets].
     *
     * Every month is written out in full before any existing one is touched, so
     * running out of space fails the import and leaves what was here.
     */
    fun replaceAll(buckets: List<StoredBucket>) {
        directory.mkdirs()
        val staged = LinkedHashMap<File, File>()
        try {
            buckets.forEach { bucket ->
                val key = monthOf(bucket.month)?.toString() ?: return@forEach
                val temporary = File(directory, "$key$SUFFIX.import")
                staged[file(key)] = temporary
                temporary.writeText(json.encodeToString(StoredBucket.serializer(), bucket))
            }
            staged.forEach { (target, temporary) -> swapIn(temporary, target) }
        } catch (e: Throwable) {
            staged.values.forEach { it.delete() }
            throw e
        }
        files().filter { it !in staged.keys }.forEach { it.delete() }
    }

    fun delete(key: String) {
        file(key).delete()
    }

    private fun swapIn(temporary: File, target: File) {
        if (temporary.renameTo(target)) return
        // renameTo will not replace on some filesystems.
        if (target.delete() && temporary.renameTo(target)) return
        temporary.delete()
        throw IOException("Could not replace ${target.name}")
    }

    private fun decode(file: File): StoredBucket? =
        runCatching { json.decodeFromString(StoredBucket.serializer(), file.readText()) }
            .onFailure { Log.w(TAG, "Unreadable listening bucket ${file.name}", it) }
            .getOrNull()

    private fun file(key: String) = File(directory, "$key$SUFFIX")

    private fun files(): List<File> = directory.listFiles()?.toList().orEmpty()

    private fun monthOf(name: String): YearMonth? = runCatching { YearMonth.parse(name) }.getOrNull()

    private companion object {
        const val TAG = "RaagaListening"
        const val SUFFIX = ".json"
        const val ASIDE = ".json.unreadable-"
    }
}
