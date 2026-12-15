package com.arwen.core.ebook

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import com.arwen.core.database.dao.BookDao
import com.arwen.core.database.entity.BookEntity
import com.arwen.core.tts.ItalianTextNormalizer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.readium.adapter.pdfium.document.PdfiumDocumentFactory
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.publication.services.content.Content
import org.readium.r2.shared.publication.services.content.content
import org.readium.r2.shared.publication.services.coverFitting
import org.readium.r2.shared.util.Url
import org.readium.r2.shared.util.asset.AssetRetriever
import org.readium.r2.shared.util.http.DefaultHttpClient
import org.readium.r2.shared.util.mediatype.MediaType
import org.readium.r2.shared.util.toAbsoluteUrl
import org.readium.r2.streamer.PublicationOpener
import org.readium.r2.streamer.parser.DefaultPublicationParser
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

@OptIn(ExperimentalReadiumApi::class)
@Singleton
class EbookRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val bookDao: BookDao,
) {
    private val httpClient by lazy { DefaultHttpClient() }
    private val assetRetriever by lazy {
        AssetRetriever(context.contentResolver, httpClient)
    }
    private val pdfFactory by lazy { PdfiumDocumentFactory(context) }
    private val publicationOpener by lazy {
        PublicationOpener(
            publicationParser = DefaultPublicationParser(
                context = context,
                httpClient = httpClient,
                assetRetriever = assetRetriever,
                pdfFactory = pdfFactory,
            ),
        )
    }

    suspend fun importEbook(uri: Uri): Result<ImportedBookResult> = withContext(Dispatchers.IO) {
        runCatching {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            } catch (_: SecurityException) {
                // Alcuni provider SAF locali non supportano persistable permission ma restano leggibili
            }

            val safUriString = uri.toString()
            val bookId = sha256(safUriString)

            val publication = openPublication(uri).getOrThrow()
            try {
                val title = publication.metadata.title?.takeIf { it.isNotBlank() }
                    ?: "Libro senza titolo"
                val author = publication.metadata.authors
                    .joinToString(", ") { it.name }
                    .takeIf { it.isNotBlank() }
                    ?: "Autore sconosciuto"

                val format = detectFormat(publication, safUriString)
                val coverPath = saveCoverBitmap(bookId, publication)
                val chapters = flattenChapters(buildChapterTree(publication))

                val existing = bookDao.getBookById(bookId)
                val now = System.currentTimeMillis()
                val entity = BookEntity(
                    id = bookId,
                    title = title,
                    author = author,
                    format = format,
                    safUri = safUriString,
                    coverPath = coverPath,
                    chapterCount = chapters.size.coerceAtLeast(1),
                    addedAtEpochMs = existing?.addedAtEpochMs ?: now,
                    lastOpenedAtEpochMs = existing?.lastOpenedAtEpochMs,
                )
                bookDao.upsert(entity)

                ImportedBookResult(
                    bookId = bookId,
                    title = title,
                    author = author,
                    format = format,
                    chapterCount = entity.chapterCount,
                )
            } finally {
                publication.close()
            }
        }
    }

    suspend fun loadChapterTree(safUri: String): Result<List<ChapterNode>> = withContext(Dispatchers.IO) {
        runCatching {
            val publication = openPublication(Uri.parse(safUri)).getOrThrow()
            try {
                buildChapterTree(publication)
            } finally {
                publication.close()
            }
        }
    }

    suspend fun extractChapterBlocks(
        safUri: String,
        chapterHref: String,
        chapterTitle: String,
        nextChapterHref: String? = null,
    ): Result<List<ExtractedBlock>> = withContext(Dispatchers.IO) {
        runCatching {
            val publication = openPublication(Uri.parse(safUri)).getOrThrow()
            try {
                val format = detectFormat(publication, safUri)
                if (format == "PDF") {
                    extractPdfBlocks(publication, chapterHref, chapterTitle, nextChapterHref)
                } else {
                    extractEpubBlocks(publication, chapterHref, chapterTitle, nextChapterHref)
                }
            } finally {
                publication.close()
            }
        }
    }

    fun flattenChapters(nodes: List<ChapterNode>): List<ChapterNode> {
        val out = mutableListOf<ChapterNode>()
        fun walk(list: List<ChapterNode>) {
            for (node in list) {
                out += node
                if (node.children.isNotEmpty()) {
                    walk(node.children)
                }
            }
        }
        walk(nodes)
        return out
    }

    private suspend fun openPublication(uri: Uri): Result<Publication> {
        val url = uri.toAbsoluteUrl()
            ?: return Result.failure(IllegalArgumentException("URI SAF non valido: $uri"))
        val asset = assetRetriever.retrieve(url).getOrNull()
            ?: return Result.failure(IllegalStateException("Impossibile accedere al file ebook"))
        val opened = publicationOpener.open(asset, allowUserInteraction = false)
        val publication = opened.getOrNull()
        return if (publication != null) {
            Result.success(publication)
        } else {
            asset.close()
            Result.failure(IllegalStateException("Impossibile aprire la pubblicazione: $opened"))
        }
    }

    private fun buildChapterTree(publication: Publication): List<ChapterNode> {
        val toc = publication.tableOfContents
        val sourceLinks = if (toc.isNotEmpty()) toc else publication.readingOrder
        var counter = 0

        fun mapLinks(links: List<Link>, depth: Int): List<ChapterNode> =
            links.mapIndexed { idx, link ->
                val orderIndex = counter++
                val cleanHref = link.url().toString()
                val title = link.title?.takeIf { it.isNotBlank() } ?: "Sezione ${idx + 1}"
                ChapterNode(
                    id = "${orderIndex}_$cleanHref",
                    title = title,
                    href = cleanHref,
                    depth = depth,
                    orderIndex = orderIndex,
                    children = mapLinks(link.children, depth + 1),
                )
            }

        return mapLinks(sourceLinks, 0)
    }

    private suspend fun extractEpubBlocks(
        publication: Publication,
        chapterHref: String,
        chapterTitle: String,
        nextChapterHref: String?,
    ): List<ExtractedBlock> {
        val targetBaseHref = chapterHref.substringBefore('#')
        val nextBaseHref = nextChapterHref?.substringBefore('#')
        val nextFragment = nextChapterHref?.substringAfter('#', "")?.takeIf { it.isNotEmpty() }

        val targetLink = findLinkForHref(publication, chapterHref)
            ?: publication.readingOrder.firstOrNull { it.url().toString().substringBefore('#') == targetBaseHref }
            ?: publication.readingOrder.firstOrNull()

        val startLocator = targetLink?.let { publication.locatorFromLink(it) }
            ?: targetBaseHref.let { href ->
                Url(href)?.let { url ->
                    Locator(
                        href = url,
                        mediaType = MediaType.XHTML,
                    )
                }
            }

        val content = publication.content(startLocator)
            ?: return emptyList()

        val blocks = mutableListOf<ExtractedBlock>()
        var blockIdx = 0
        var started = false

        val elements = content.elements()
        for (element in elements) {
            val elemHref = element.locator.href.toString()
            val elemBaseHref = elemHref.substringBefore('#')
            val elemFragment = element.locator.locations.fragments.firstOrNull()

            if (!started) {
                if (elemBaseHref == targetBaseHref) {
                    started = true
                } else {
                    continue
                }
            } else {
                // Fermati se siamo passati a un'altra risorsa spine rispetto al capitolo richiesto
                if (elemBaseHref != targetBaseHref) {
                    if (nextBaseHref == null || elemBaseHref == nextBaseHref || !isBetweenInReadingOrder(publication, targetBaseHref, elemBaseHref, nextBaseHref)) {
                        break
                    }
                } else if (nextBaseHref == targetBaseHref && nextFragment != null && elemFragment == nextFragment) {
                    break
                }
            }

            if (element is Content.TextElement) {
                val raw = element.text.trim()
                if (raw.isEmpty()) continue

                val isHeading = element.role is Content.TextElement.Role.Heading
                val locatorJson = element.locator.toJSON().toString()
                if (isHeading) {
                    val normalized = ItalianTextNormalizer.normalize(raw)
                    if (normalized.isNotEmpty()) {
                        blocks += ExtractedBlock(
                            index = blockIdx++,
                            rawText = raw,
                            normalizedText = normalized,
                            isHeading = true,
                            isDialogue = false,
                            locatorJson = locatorJson,
                        )
                    }
                } else {
                    val segments = ItalianTextNormalizer.extractDialogueAwareSegments(raw)
                    for (seg in segments) {
                        blocks += ExtractedBlock(
                            index = blockIdx++,
                            rawText = raw,
                            normalizedText = seg.text,
                            isHeading = false,
                            isDialogue = seg.isDialogue,
                            locatorJson = locatorJson,
                        )
                    }
                }
            }
        }

        if (blocks.isEmpty() && chapterTitle.isNotBlank()) {
            val fallbackLocator = startLocator?.toJSON()?.toString()
                ?: JSONObject().put("href", targetBaseHref).toString()
            blocks += ExtractedBlock(
                index = 0,
                rawText = chapterTitle,
                normalizedText = ItalianTextNormalizer.normalize(chapterTitle),
                isHeading = true,
                locatorJson = fallbackLocator,
            )
        }

        return blocks
    }

    private suspend fun extractPdfBlocks(
        publication: Publication,
        chapterHref: String,
        chapterTitle: String,
        nextChapterHref: String?,
    ): List<ExtractedBlock> {
        val readingOrder = publication.readingOrder
        val startIndex = findReadingOrderIndex(readingOrder, chapterHref).coerceAtLeast(0)
        val endIndexExclusive = if (nextChapterHref != null) {
            val nextIdx = findReadingOrderIndex(readingOrder, nextChapterHref)
            if (nextIdx > startIndex) nextIdx else readingOrder.size
        } else {
            readingOrder.size
        }

        val pageLinks = readingOrder.subList(startIndex, endIndexExclusive.coerceAtMost(readingOrder.size))
        val rawPages = mutableListOf<Pair<Link, String>>()

        // Usa ContentService se il PDF lo espone, altrimenti legge testo per pagina se disponibile
        for (link in pageLinks) {
            val locator = publication.locatorFromLink(link)
            val pageText = publication.content(locator)
                ?.elements()
                ?.takeWhile { it.locator.href.toString().substringBefore('#') == link.url().toString().substringBefore('#') }
                ?.filterIsInstance<Content.TextElement>()
                ?.joinToString("\n") { it.text.trim() }
                .orEmpty()
            if (pageText.isNotBlank()) {
                rawPages += link to pageText
            }
        }

        val repeatedHeaders = ItalianTextNormalizer.detectRepeatedHeaders(rawPages.map { it.second })
        val blocks = mutableListOf<ExtractedBlock>()
        var blockIdx = 0

        if (chapterTitle.isNotBlank()) {
            val titleLink = pageLinks.firstOrNull()
            val titleLocator = titleLink?.let { publication.locatorFromLink(it)?.toJSON()?.toString() }
                ?: JSONObject().put("href", chapterHref).toString()
            blocks += ExtractedBlock(
                index = blockIdx++,
                rawText = chapterTitle,
                normalizedText = ItalianTextNormalizer.normalize(chapterTitle),
                isHeading = true,
                locatorJson = titleLocator,
            )
        }

        for ((link, pageRaw) in rawPages) {
            val pageLocatorJson = publication.locatorFromLink(link)?.toJSON()?.toString()
                ?: JSONObject().put("href", link.url().toString()).toString()
            val paragraphs = pageRaw.split(Regex("""\n{2,}"""))
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            for (para in paragraphs) {
                val segments = ItalianTextNormalizer.extractDialogueAwareSegments(para, repeatedHeaders)
                for (seg in segments) {
                    blocks += ExtractedBlock(
                        index = blockIdx++,
                        rawText = para,
                        normalizedText = seg.text,
                        isHeading = false,
                        isDialogue = seg.isDialogue,
                        locatorJson = pageLocatorJson,
                    )
                }
            }
        }

        return blocks
    }

    private fun isBetweenInReadingOrder(
        publication: Publication,
        startHref: String,
        currentHref: String,
        endHref: String,
    ): Boolean {
        val order = publication.readingOrder.map { it.url().toString().substringBefore('#') }
        val s = order.indexOf(startHref)
        val c = order.indexOf(currentHref)
        val e = order.indexOf(endHref)
        return s >= 0 && c > s && e > c
    }

    private fun findLinkForHref(publication: Publication, href: String): Link? {
        val base = href.substringBefore('#')
        fun search(links: List<Link>): Link? {
            for (link in links) {
                if (link.url().toString() == href) return link
                search(link.children)?.let { return it }
            }
            for (link in links) {
                if (link.url().toString().substringBefore('#') == base) return link
            }
            return null
        }
        return search(publication.tableOfContents) ?: search(publication.readingOrder)
    }

    private fun findReadingOrderIndex(readingOrder: List<Link>, href: String): Int {
        val base = href.substringBefore('#')
        return readingOrder.indexOfFirst {
            val itemHref = it.url().toString()
            itemHref == href || itemHref.substringBefore('#') == base
        }
    }

    private suspend fun saveCoverBitmap(bookId: String, publication: Publication): String? {
        val bitmap = runCatching {
            publication.coverFitting(android.util.Size(480, 720))
        }.getOrNull() ?: return null

        val coversDir = File(context.filesDir, "covers").apply { mkdirs() }
        val file = File(coversDir, "$bookId.jpg")
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
        }
        return file.absolutePath
    }

    private fun detectFormat(publication: Publication, safUri: String): String {
        val hasPdfReadingOrder = publication.readingOrder.any {
            it.mediaType == MediaType.PDF || it.url().toString().endsWith(".pdf", ignoreCase = true)
        }
        return if (hasPdfReadingOrder || safUri.endsWith(".pdf", ignoreCase = true)) "PDF" else "EPUB"
    }

    private fun sha256(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }
}
