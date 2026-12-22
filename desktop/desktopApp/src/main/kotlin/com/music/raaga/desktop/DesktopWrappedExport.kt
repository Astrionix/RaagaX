package com.music.raaga.desktop

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO

/** Saves a captured 9:16 Wrapped story or summary card as PNG into `Pictures/Raaga` and clipboard. */
internal object DesktopWrappedExport {

    fun defaultExportDirectory(): Path {
        val home = System.getProperty("user.home").orEmpty().ifBlank { "." }
        val pictures = Path.of(home, "Pictures")
        val target = if (Files.isDirectory(pictures)) pictures.resolve("Raaga") else Path.of(home, "Raaga")
        Files.createDirectories(target)
        return target
    }

    fun savePng(bitmap: ImageBitmap, slug: String): Result<Path> = runCatching {
        val skiaImage = Image.makeFromBitmap(bitmap.asSkiaBitmap())
        val data = skiaImage.encodeToData(EncodedImageFormat.PNG, 100)
            ?: error("Could not encode PNG card")
        val safeSlug = slug.lowercase().replace(Regex("[^a-z0-9_-]+"), "-").trim('-').ifBlank { "card" }
        val out = defaultExportDirectory().resolve("raaga-wrapped-$safeSlug.png")
        Files.write(out, data.bytes)
        out
    }

    fun copyToClipboard(bitmap: ImageBitmap): Boolean = runCatching {
        val skiaImage = Image.makeFromBitmap(bitmap.asSkiaBitmap())
        val data = skiaImage.encodeToData(EncodedImageFormat.PNG, 100) ?: return false
        val buffered: BufferedImage = ImageIO.read(ByteArrayInputStream(data.bytes)) ?: return false
        val transferable = object : Transferable {
            override fun getTransferDataFlavors(): Array<DataFlavor> = arrayOf(DataFlavor.imageFlavor)
            override fun isDataFlavorSupported(flavor: DataFlavor?): Boolean = flavor == DataFlavor.imageFlavor
            override fun getTransferData(flavor: DataFlavor?): Any {
                if (flavor != DataFlavor.imageFlavor) throw UnsupportedFlavorException(flavor)
                return buffered
            }
        }
        Toolkit.getDefaultToolkit().systemClipboard.setContents(transferable, null)
        true
    }.getOrDefault(false)
}
