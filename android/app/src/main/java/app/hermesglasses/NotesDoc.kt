package app.hermesglasses

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** The notes as a Word document, which Google Docs opens too, with every photo where it was taken. */
object NotesDoc {
    const val TYPE = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    private const val WIDTH = 5_486_400L // 15.24 cm, in the units Word measures pictures in
    private const val HEIGHT = 6_400_000L

    private fun x(s: String) = s.filter { it == '\n' || it == '\t' || it >= ' ' && it != '\uFFFE' && it != '\uFFFF' }.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
    private fun run(s: String) = "<w:r><w:t xml:space=\"preserve\">${x(s)}</w:t></w:r>"
    private fun p(s: String, style: String = "") = "<w:p>${if (style.isEmpty()) "" else "<w:pPr><w:pStyle w:val=\"$style\"/></w:pPr>"}${run(s)}</w:p>"
    private fun item(s: String, list: Int) = "<w:p><w:pPr><w:pStyle w:val=\"ListParagraph\"/><w:numPr><w:ilvl w:val=\"0\"/><w:numId w:val=\"$list\"/></w:numPr></w:pPr>${run(s)}</w:p>"

    /** How wide and high a JPEG is, or null if it isn't one. */
    fun size(jpeg: ByteArray): Pair<Int, Int>? {
        fun b(i: Int) = jpeg[i].toInt() and 0xFF
        if (jpeg.size < 12 || b(0) != 0xFF || b(1) != 0xD8) return null
        var i = 2
        while (i + 9 < jpeg.size) {
            if (b(i) != 0xFF) { i++; continue }
            val mark = b(i + 1)
            if (mark in 0xC0..0xCF && mark !in listOf(0xC4, 0xC8, 0xCC)) return (b(i + 7) shl 8 or b(i + 8)) to (b(i + 5) shl 8 or b(i + 6))
            i += if (mark == 0xFF) 1 else if (mark in 0xD0..0xD9 || mark == 0x01) 2 else 2 + (b(i + 2) shl 8 or b(i + 3))
        }
        return null
    }

    private fun picture(n: Int, size: Pair<Int, Int>, says: String): String {
        var w = WIDTH; var h = w * size.second / size.first
        if (h > HEIGHT) { h = HEIGHT; w = h * size.first / size.second }
        return "<w:p><w:pPr><w:pStyle w:val=\"Picture\"/></w:pPr><w:r><w:drawing><wp:inline distT=\"0\" distB=\"0\" distL=\"0\" distR=\"0\"><wp:extent cx=\"$w\" cy=\"$h\"/><wp:docPr id=\"$n\" name=\"Photo $n\" descr=\"${x(says)}\"/>" +
            "<a:graphic xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\"><a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/picture\"><pic:pic xmlns:pic=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">" +
            "<pic:nvPicPr><pic:cNvPr id=\"$n\" name=\"photo$n.jpg\"/><pic:cNvPicPr/></pic:nvPicPr><pic:blipFill><a:blip r:embed=\"photo$n\"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>" +
            "<pic:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"$w\" cy=\"$h\"/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></pic:spPr></pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>" +
            p(if (says.isEmpty()) "Photo $n" else "Photo $n: $says", "Caption")
    }

    /** [photos]: by number, as in the text's "[Photo 1]". One that is gone is only named. */
    fun make(n: Note, text: String, photos: Map<Int, ByteArray>): ByteArray {
        val sized = photos.mapNotNull { (i, jpeg) -> size(jpeg)?.let { i to (it to jpeg) } }.toMap()
        val body = StringBuilder(p(n.title.ifEmpty { "Notes" }, "Title")).append(p("${n.whenItWas()}, ${n.long}", "Subtitle"))
        if (n.summary.isNotEmpty()) n.summary.split("\n").filter { it.isNotBlank() }.forEach { body.append(p(it)) }
        if (n.tasks.isNotEmpty()) { body.append(p("To do", "Heading1")); n.tasks.forEach { body.append(item(it, 1)) } }
        if (n.facts.isNotEmpty()) { body.append(p("Worth keeping", "Heading1")); n.facts.forEach { body.append(item(it, 2)) } }
        if (n.unclear.isNotEmpty()) body.append(p(n.unclear))
        body.append(p("What was said", "Heading1")).append(p("Written down by a machine, so names and numbers can be wrong.", "Subtitle"))
        for (part in NoteWords.parts(text)) when (part) {
            is NoteWords.Part.Words -> part.text.split("\n").filter { it.isNotBlank() }.forEach { body.append(p(it)) }
            is NoteWords.Part.Photo -> { val says = n.shots.firstOrNull { it.n == part.n }?.says.orEmpty(); sized[part.n]?.let { body.append(picture(part.n, it.first, says)) } ?: body.append(p("Photo ${part.n}${if (says.isEmpty()) "" else ": $says"}", "Caption")) }
        }
        return pack(body, sized)
    }

    /** One check of a piece against its sample, for [report]. [photo]: both next to each other. */
    data class Checked(val sample: String, val about: String, val whenItWas: String, val verdict: Verdict, val photo: ByteArray?)

    /** Checks of samples as a Word document for the supplier. */
    fun report(title: String, day: String, all: List<Checked>): ByteArray {
        val sized = all.mapIndexedNotNull { i, c -> c.photo?.let { jpeg -> size(jpeg)?.let { i + 1 to (it to jpeg) } } }.toMap()
        val body = StringBuilder(p(title, "Title")).append(p("$day, ${all.size} ${if (all.size == 1) "piece" else "pieces"} checked against the approved sample", "Subtitle"))
        all.forEachIndexed { i, c ->
            body.append(p("${c.sample}, ${c.whenItWas}", "Heading1"))
            if (c.about.isNotEmpty()) body.append(p("Approved sample: ${c.about}", "Subtitle"))
            sized[i + 1]?.let { body.append(picture(i + 1, it.first, "approved sample on the left, checked piece on the right")) }
            body.append(p(c.verdict.says))
            c.verdict.differences.forEach { body.append(item(it, 2)) }
            if (c.verdict.byHand.isNotEmpty()) { body.append(p("Still to check by hand:")); c.verdict.byHand.forEach { body.append(item(it, 1)) } }
        }
        body.append(p("Compared from photos by an AI, so measurements, exact colours and small details have to be confirmed by hand.", "Subtitle"))
        return pack(body, sized)
    }

    private fun pack(body: CharSequence, sized: Map<Int, Pair<Pair<Int, Int>, ByteArray>>): ByteArray {
        val w = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"; val r = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"; val pkg = "http://schemas.openxmlformats.org/package/2006"
        val head = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
        fun style(id: String, name: String, para: String, look: String, base: String = "Normal") = "<w:style w:type=\"paragraph\" w:styleId=\"$id\"><w:name w:val=\"$name\"/><w:basedOn w:val=\"$base\"/><w:next w:val=\"Normal\"/><w:pPr>$para</w:pPr><w:rPr>$look</w:rPr></w:style>"
        fun list(id: Int, sign: String) = "<w:abstractNum w:abstractNumId=\"$id\"><w:multiLevelType w:val=\"hybridMultilevel\"/><w:lvl w:ilvl=\"0\"><w:start w:val=\"1\"/><w:numFmt w:val=\"bullet\"/><w:lvlText w:val=\"$sign\"/><w:lvlJc w:val=\"left\"/><w:pPr><w:ind w:left=\"500\" w:hanging=\"360\"/></w:pPr></w:lvl></w:abstractNum>"
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            fun put(name: String, bytes: ByteArray) { z.putNextEntry(ZipEntry(name)); z.write(bytes); z.closeEntry() }
            fun put(name: String, xml: String) = put(name, (head + xml).toByteArray())
            put("[Content_Types].xml", "<Types xmlns=\"$pkg/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Default Extension=\"jpg\" ContentType=\"image/jpeg\"/>" +
                listOf("document" to "document.main", "styles" to "styles", "numbering" to "numbering").joinToString("") { "<Override PartName=\"/word/${it.first}.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.${it.second}+xml\"/>" } + "</Types>")
            put("_rels/.rels", "<Relationships xmlns=\"$pkg/relationships\"><Relationship Id=\"doc\" Type=\"$r/officeDocument\" Target=\"word/document.xml\"/></Relationships>")
            put("word/document.xml", "<w:document xmlns:w=\"$w\" xmlns:r=\"$r\" xmlns:wp=\"http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing\"><w:body>$body<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/><w:pgMar w:top=\"1300\" w:right=\"1300\" w:bottom=\"1300\" w:left=\"1300\" w:header=\"700\" w:footer=\"700\" w:gutter=\"0\"/></w:sectPr></w:body></w:document>")
            put("word/_rels/document.xml.rels", "<Relationships xmlns=\"$pkg/relationships\"><Relationship Id=\"styles\" Type=\"$r/styles\" Target=\"styles.xml\"/><Relationship Id=\"numbering\" Type=\"$r/numbering\" Target=\"numbering.xml\"/>" +
                sized.keys.joinToString("") { "<Relationship Id=\"photo$it\" Type=\"$r/image\" Target=\"media/photo$it.jpg\"/>" } + "</Relationships>")
            put("word/styles.xml", "<w:styles xmlns:w=\"$w\"><w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii=\"Calibri\" w:hAnsi=\"Calibri\"/><w:sz w:val=\"22\"/><w:szCs w:val=\"22\"/></w:rPr></w:rPrDefault><w:pPrDefault><w:pPr><w:spacing w:after=\"140\" w:line=\"276\" w:lineRule=\"auto\"/></w:pPr></w:pPrDefault></w:docDefaults>" +
                "<w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\"><w:name w:val=\"Normal\"/></w:style>" + style("Title", "Title", "<w:spacing w:after=\"60\"/>", "<w:sz w:val=\"44\"/><w:szCs w:val=\"44\"/>") + style("Subtitle", "Subtitle", "<w:spacing w:after=\"240\"/>", "<w:color w:val=\"6B6B76\"/>") +
                style("Heading1", "heading 1", "<w:keepNext/><w:spacing w:before=\"320\" w:after=\"100\"/><w:outlineLvl w:val=\"0\"/>", "<w:b/><w:bCs/><w:sz w:val=\"28\"/><w:szCs w:val=\"28\"/>") + style("ListParagraph", "List Paragraph", "<w:spacing w:after=\"60\"/>", "") +
                style("Picture", "Picture", "<w:keepNext/><w:spacing w:before=\"160\" w:after=\"60\"/>", "") + style("Caption", "caption", "<w:spacing w:after=\"240\"/>", "<w:color w:val=\"6B6B76\"/><w:sz w:val=\"20\"/><w:szCs w:val=\"20\"/>") + "</w:styles>")
            put("word/numbering.xml", "<w:numbering xmlns:w=\"$w\">${list(0, "☐")}${list(1, "•")}<w:num w:numId=\"1\"><w:abstractNumId w:val=\"0\"/></w:num><w:num w:numId=\"2\"><w:abstractNumId w:val=\"1\"/></w:num></w:numbering>")
            sized.forEach { (i, it) -> put("word/media/photo$i.jpg", it.second) }
        }
        return out.toByteArray()
    }
}
