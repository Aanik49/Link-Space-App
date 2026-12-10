package com.linkspace.app.data

import com.linkspace.app.data.backup.BackupException
import com.linkspace.app.data.backup.BackupFormat
import com.linkspace.app.data.backup.BackupMapper
import com.linkspace.app.data.backup.BackupParser
import com.linkspace.app.data.backup.BackupProblem
import com.linkspace.app.data.backup.Csv
import com.linkspace.app.data.local.entity.CollectionEntity
import com.linkspace.app.data.local.entity.ItemCollectionCrossRef
import com.linkspace.app.data.local.entity.ItemTagCrossRef
import com.linkspace.app.data.local.entity.SavedItemEntity
import com.linkspace.app.data.local.entity.TagEntity
import com.linkspace.app.domain.model.ItemType
import com.linkspace.app.domain.model.ReadStatus
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream

class BackupParserTest {
    private val now = 1_700_000_000_000L

    private fun file(items: String = "", extra: String = "", version: Int = 1, format: String = "linkspace-backup", counts: String = "") =
        """{"format":"$format","schemaVersion":$version,"exportedAt":$now,"items":[$items]$extra$counts}"""

    private fun item(id: String = "a1", type: String = "LINK", url: String? = "https://example.com/page", title: String = "Example", extra: String = "") =
        """{"id":"$id","type":"$type",${if (url != null) "\"url\":\"$url\"," else ""}"title":"$title","createdAt":1600000000000$extra}"""

    private fun problem(block: () -> Unit): BackupProblem {
        try { block() } catch (e: BackupException) { return e.problem }
        fail("expected BackupException"); throw IllegalStateException()
    }

    @Test fun `valid backup parses with relationships`() {
        val text = file(
            items = item("i1") + "," + item("i2", "NOTE", url = null, title = "Note"),
            extra = ""","collections":[{"id":"c1","name":"Reading","color":"#112233"}],"tags":[{"id":"t1","name":"Design"}],""" +
                """"itemCollections":[{"itemId":"i1","collectionId":"c1","addedAt":5}],"itemTags":[{"itemId":"i1","tagId":"t1"}],""" +
                """"reminders":[{"id":"r1","itemId":"i1","remindAt":1900000000000,"done":false}]""",
        )
        val b = BackupParser.parse(text, now = now)
        assertEquals(2, b.items.size); assertEquals(1, b.collections.size); assertEquals(1, b.tags.size)
        assertEquals("c1", b.itemCollections.single().collectionId); assertEquals("t1", b.itemTags.single().tagId)
        assertEquals(1, b.reminders.size); assertTrue(b.rejected.isEmpty()); assertEquals("example.com", b.items[0].domain)
    }

    @Test fun `missing optional fields get defaults`() {
        val b = BackupParser.parse(file(items = """{"id":"x","type":"NOTE","title":"Just a note","createdAt":10}"""), now = now)
        val i = b.items.single()
        assertEquals(true, i.isInbox); assertFalse(i.isFavorite); assertFalse(i.isArchived); assertNull(i.note); assertEquals(10L, i.updatedAt)
    }

    @Test fun `unicode text survives a round trip through the exporter format`() {
        val text = "Café 日本語 🎉 \"quoted\"\nline two, with comma"
        val entity = SavedItemEntity(id = "u1", type = ItemType.NOTE, title = "Ünïcode ✓ 🎉", content = text, createdAt = 1000)
        val tag = TagEntity(id = "t1", name = "日本")
        val col = CollectionEntity(id = "c1", name = "Коллекция")
        val json = """{"format":"linkspace-backup","schemaVersion":1,"items":[${BackupMapper.item(entity)}],"collections":[${BackupMapper.collection(col)}],"tags":[${BackupMapper.tag(tag)}],""" +
            """"itemCollections":[${BackupMapper.itemCollection(ItemCollectionCrossRef("u1", "c1", 7))}],"itemTags":[${BackupMapper.itemTag(ItemTagCrossRef("u1", "t1"))}]}"""
        val b = BackupParser.read(ByteArrayInputStream(json.toByteArray(Charsets.UTF_8)), now = now)
        assertEquals("Ünïcode ✓ 🎉", b.items.single().title); assertEquals(text, b.items.single().note)
        assertEquals("Коллекция", b.collections.single().name); assertEquals("日本", b.tags.single().name)
        assertEquals(1, b.itemCollections.size); assertEquals(1, b.itemTags.size)
    }

    @Test fun `byte order mark is accepted`() {
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + file(items = item()).toByteArray()
        assertEquals(1, BackupParser.read(ByteArrayInputStream(bytes), now = now).items.size)
    }

    @Test fun `invalid json is refused`() {
        assertEquals(BackupProblem.NOT_A_BACKUP, problem { BackupParser.parse("{ not json", now = now) })
        assertEquals(BackupProblem.NOT_A_BACKUP, problem { BackupParser.parse("[1,2,3]", now = now) })
        assertEquals(BackupProblem.NOT_A_BACKUP, problem { BackupParser.parse("", now = now) })
    }

    @Test fun `other json is not a linkspace backup`() {
        assertEquals(BackupProblem.NOT_A_BACKUP, problem { BackupParser.parse("""{"hello":"world"}""", now = now) })
        assertEquals(BackupProblem.NOT_A_BACKUP, problem { BackupParser.parse(file(format = "something-else"), now = now) })
    }

    @Test fun `broken utf8 bytes are refused`() {
        val bytes = file(items = item()).toByteArray() + byteArrayOf(0xC3.toByte(), 0x28)
        assertEquals(BackupProblem.BAD_ENCODING, problem { BackupParser.read(ByteArrayInputStream(bytes), now = now) })
    }

    @Test fun `newer and unsupported schema versions are refused with a clear reason`() {
        assertEquals(BackupProblem.NEWER_VERSION, problem { BackupParser.parse(file(version = BackupFormat.SCHEMA_VERSION + 1), now = now) })
        assertEquals(BackupProblem.UNSUPPORTED_VERSION, problem { BackupParser.parse(file(version = 0), now = now) })
        assertEquals(BackupProblem.NOT_A_BACKUP, problem { BackupParser.parse("""{"format":"linkspace-backup","schemaVersion":"1"}""", now = now) })
    }

    @Test fun `an older backup is upgraded step by step and keeps its data`() {
        // Pretend the app is at schema 2 and version 1 called the note field "text".
        val step: (JSONObject) -> JSONObject = { root ->
            val items = root.getJSONArray("items")
            for (i in 0 until items.length()) items.getJSONObject(i).let { o -> if (o.has("text")) o.put("note", o.remove("text")) }
            root
        }
        val old = file(items = """{"id":"n1","type":"NOTE","title":"Old","text":"body","createdAt":1}""")
        val b = BackupParser.parse(old, steps = mapOf(1 to step), now = now, current = 2)
        assertEquals("body", b.items.single().note); assertEquals(1, b.migratedFrom); assertEquals(2, b.schemaVersion)
        assertFalse("items.text" in b.ignoredFields)
        // No step for the version in the file: refused, never guessed.
        assertEquals(BackupProblem.UNSUPPORTED_VERSION, problem { BackupParser.parse(old, steps = emptyMap(), now = now, current = 2) })
    }

    @Test fun `an unknown field in the current version is reported not dropped silently`() {
        val b = BackupParser.parse(file(items = """{"id":"n1","type":"NOTE","title":"Old","text":"body","createdAt":1}"""), now = now)
        assertTrue("items.text" in b.ignoredFields); assertNull(b.items.single().note)
    }

    @Test fun `unknown fields are reported not hidden`() {
        val b = BackupParser.parse(file(items = item(extra = ""","rating":5"""), extra = ""","somethingNew":1"""), now = now)
        assertTrue("items.rating" in b.ignoredFields); assertTrue("somethingNew" in b.ignoredFields)
        assertEquals(1, b.items.size)
    }

    @Test fun `cut off or edited file is detected by the footer counts`() {
        val counts = ""","counts":{"items":3,"collections":0,"tags":0,"itemCollections":0,"itemTags":0,"reminders":0}"""
        assertEquals(BackupProblem.INCOMPLETE, problem { BackupParser.parse(file(items = item(), counts = counts), now = now) })
        val truncated = file(items = item()).dropLast(25)
        assertEquals(BackupProblem.NOT_A_BACKUP, problem { BackupParser.parse(truncated, now = now) })
    }

    @Test fun `unsafe ids and urls are rejected and reported`() {
        val text = file(
            items = listOf(
                item("../../etc/passwd"), item("ok1"), item("bad id with spaces"),
                item("js1", url = "javascript:alert(1)"), item("file1", url = "file:///data/data/x"), item("int1", url = "intent://x#Intent;end"),
                item("auth1", url = "https://user:pw@example.com/"), item("good2", url = "https://example.org/a"),
            ).joinToString(","),
        )
        val b = BackupParser.parse(text, now = now)
        assertEquals(setOf("ok1", "good2"), b.items.map { it.id }.toSet())
        assertEquals(6, b.rejected.size)
    }

    @Test fun `unknown type and link without url are rejected`() {
        val b = BackupParser.parse(file(items = item("t1", type = "HOLOGRAM") + "," + item("l1", url = null) + "," + item("n1", "NOTE", null)), now = now)
        assertEquals(listOf("n1"), b.items.map { it.id }); assertEquals(2, b.rejected.size)
    }

    @Test fun `duplicate ids inside the file keep the first`() {
        val b = BackupParser.parse(file(items = item("d1", title = "First") + "," + item("d1", title = "Second", url = "https://example.net")), now = now)
        assertEquals("First", b.items.single().title); assertEquals(1, b.rejected.size)
    }

    @Test fun `relations to missing records are counted not imported`() {
        val b = BackupParser.parse(
            file(items = item("i1"), extra = ""","collections":[{"id":"c1","name":"A"}],"itemCollections":[{"itemId":"i1","collectionId":"c1"},{"itemId":"i1","collectionId":"nope"},{"itemId":"ghost","collectionId":"c1"}]"""),
            now = now,
        )
        assertEquals(1, b.itemCollections.size); assertEquals(2, b.orphanRelations)
    }

    @Test fun `oversize text is shortened and counted`() {
        val b = BackupParser.parse(file(items = item(title = "x".repeat(BackupFormat.MAX_TITLE + 50))), now = now)
        assertEquals(BackupFormat.MAX_TITLE, b.items.single().title.length); assertTrue(b.adjusted > 0)
    }

    @Test fun `file bigger than the limit is refused before parsing`() {
        val huge = object : java.io.InputStream() {
            var left = BackupFormat.MAX_BYTES + 10
            override fun read(): Int = if (left-- > 0) 'a'.code else -1
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (left <= 0) return -1
                val n = minOf(len.toLong(), left).toInt(); left -= n; java.util.Arrays.fill(b, off, off + n, 'a'.code.toByte()); return n
            }
        }
        assertEquals(BackupProblem.TOO_LARGE, problem { BackupParser.read(huge, now = now) })
    }

    @Test fun `deeply nested json cannot overflow the stack`() {
        assertEquals(BackupProblem.NOT_A_BACKUP, problem { BackupParser.parse("[".repeat(50_000) + "]".repeat(50_000), now = now) })
        assertEquals(BackupProblem.NOT_A_BACKUP, problem { BackupParser.parse("""{"format":"linkspace-backup","schemaVersion":1,"items":""" + "[".repeat(5_000) + "]".repeat(5_000) + "}", now = now) })
    }

    @Test fun `path from the backup is never used for attachments`() {
        val b = BackupParser.parse(file(items = item("p1", "PDF", url = null, extra = ""","attachmentName":"../../databases/linkspace.db","mimeType":"application/pdf"""")), now = now)
        val i = b.items.single()
        assertEquals("linkspace.db", i.attachmentName) // display text only, stripped to a bare name
        assertTrue(i.hadAttachment)
    }

    // ---------- CSV ----------

    @Test fun `csv escapes commas quotes and newlines`() {
        assertEquals("plain", Csv.cell("plain"))
        assertEquals("\"a,b\"", Csv.cell("a,b"))
        assertEquals("\"say \"\"hi\"\"\"", Csv.cell("say \"hi\""))
        assertEquals("\"line1\nline2\"", Csv.cell("line1\nline2"))
        assertEquals("", Csv.cell(null))
    }

    @Test fun `csv keeps unicode and blocks spreadsheet formulas`() {
        assertEquals("日本語 🎉", Csv.cell("日本語 🎉"))
        assertEquals("'=HYPERLINK(\"x\")".let { "\"" + it.replace("\"", "\"\"") + "\"" }, Csv.cell("=HYPERLINK(\"x\")"))
        assertEquals("'+1", Csv.cell("+1")); assertEquals("'@cmd", Csv.cell("@cmd")); assertEquals("'-2", Csv.cell("-2"))
    }

    @Test fun `csv row has the header columns`() {
        val e = SavedItemEntity(id = "i", type = ItemType.LINK, title = "T, \"x\"", url = "https://a.com", createdAt = 0, updatedAt = 0)
        val row = Csv.itemRow(e, listOf("A", "B"), listOf("t"), null)
        assertTrue(row.endsWith("\r\n")); assertTrue(row.contains(",A; B,")); assertTrue(row.contains("\"T, \"\"x\"\"\"")); assertEquals(19, Csv.HEADER.size)
    }

    @Test fun `reading status and queue time are read from a backup`() {
        val b = BackupParser.parse(file(items = item("a", extra = ""","readStatus":"READING","queuedAt":1650000000000""") + "," + item("b", extra = ""","readStatus":"done" """)), now = now)
        assertEquals(ReadStatus.READING, b.items[0].readStatus); assertEquals(1_650_000_000_000L, b.items[0].queuedAt)
        assertEquals(ReadStatus.DONE, b.items[1].readStatus); assertNull(b.items[1].queuedAt)
    }

    @Test fun `a backup without reading status means unread, and an unknown value is reported and reset`() {
        val old = BackupParser.parse(file(items = item("a")), now = now)
        assertEquals(ReadStatus.UNREAD, old.items.single().readStatus); assertNull(old.items.single().queuedAt)
        assertTrue(old.ignoredFields.isEmpty())
        val odd = BackupParser.parse(file(items = item("a", extra = ""","readStatus":"BANANA" """)), now = now)
        assertEquals(ReadStatus.UNREAD, odd.items.single().readStatus)
        assertTrue(odd.adjusted > 0)
    }

    @Test fun `reading status survives the exporter and the parser`() {
        val e = SavedItemEntity(id = "r1", type = ItemType.LINK, title = "T", url = "https://example.com/x", normalizedUrl = "example.com/x", createdAt = 1000, readStatus = ReadStatus.DONE, queuedAt = 4242)
        val o = BackupMapper.item(e)
        assertEquals("DONE", o.getString("readStatus")); assertEquals(4242L, o.getLong("queuedAt"))
        val back = BackupParser.parse(file(items = o.toString()), now = now).items.single()
        assertEquals(ReadStatus.DONE, back.readStatus); assertEquals(4242L, back.queuedAt)
        assertEquals("reading_status", Csv.HEADER.last())
        assertTrue(Csv.itemRow(e, emptyList(), emptyList(), null).trimEnd().endsWith(",DONE"))
    }
}
