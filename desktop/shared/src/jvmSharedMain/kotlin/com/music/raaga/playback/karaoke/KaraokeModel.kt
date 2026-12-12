package com.music.raaga.playback.karaoke

/**
 * The vocal-separation model, shipped inside the app on every platform:
 * UVR-MDX-NET 9482 from Ultimate Vocal Remover's public release (MIT), 30 MB.
 */
object KaraokeModel {

    /** The file's name in the app's assets — and the desktop jar's `models/`. */
    const val ASSET = "UVR_MDXNET_9482.onnx"

    val model = MdxModel.MDX_9482

    private val lock = Any()

    @Volatile
    private var locate: (() -> String)? = null

    @Volatile
    private var path: String? = null

    fun install(locate: () -> String) {
        this.locate = locate
    }

    val installed: Boolean get() = locate != null

    fun path(): String = path ?: synchronized(lock) {
        path ?: requireNotNull(locate) { "karaoke model not installed" }().also { path = it }
    }
}
