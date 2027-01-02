package com.jpishimwe.syncplayer.data

import com.jpishimwe.syncplayer.model.AlbumSpelling
import com.jpishimwe.syncplayer.model.ArtistAliasEntity
import com.jpishimwe.syncplayer.model.ArtistSpelling
import com.jpishimwe.syncplayer.model.LibraryNames
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Which names are one name, and which spelling wins (#168). */
class NameSpellingsTest {
    @Test
    fun `artists that differ in capitals take the spelling most songs use`() {
        val map =
            spellings(
                names("OrelSan", songs = 15),
                names("Orelsan", album = "Other", songs = 10),
            )

        assertEquals(setOf(ArtistSpelling("Orelsan", "OrelSan")), map.artists)
    }

    @Test
    fun `a tie goes to the spelling that sorts first in binary order`() {
        val rows = listOf(names("Mc Solaar", songs = 2), names("MC Solaar", songs = 2))

        val expected = setOf(ArtistSpelling("Mc Solaar", "MC Solaar"))
        assertEquals(expected, NameSpellings.of(rows, emptyList()).artists)
        assertEquals(expected, NameSpellings.of(rows.reversed(), emptyList()).artists)
    }

    @Test
    fun `album titles that differ in capitals are joined`() {
        val map =
            spellings(
                names("OrelSan", album = "Le Chant des sirènes", songs = 9),
                names("OrelSan", album = "Le Chant Des Sirènes", songs = 6),
                names("OrelSan", album = "Perdu d'avance", songs = 5),
                names("OrelSan", album = "Perdu D'avance", songs = 2),
                names("Vampire Weekend", album = "Modern Vampires Of The City", songs = 11),
                names("Vampire Weekend", album = "Modern Vampires of the City", songs = 1),
            )

        assertEquals(
            setOf(
                AlbumSpelling("Le Chant Des Sirènes", "OrelSan", "Le Chant des sirènes"),
                AlbumSpelling("Perdu D'avance", "OrelSan", "Perdu d'avance"),
                AlbumSpelling(
                    "Modern Vampires of the City",
                    "Vampire Weekend",
                    "Modern Vampires Of The City",
                ),
            ),
            map.albums,
        )
    }

    @Test
    fun `one album split by its artist's two spellings is joined under the shown artist`() {
        val map =
            spellings(
                names("OrelSan", album = "Civilisation", songs = 3),
                names("Orelsan", album = "CIVILISATION", songs = 2),
            )

        assertEquals(
            setOf(AlbumSpelling("CIVILISATION", "OrelSan", "Civilisation")),
            map.albums,
        )
    }

    @Test
    fun `the same title by two artists is never joined`() {
        val map =
            spellings(
                names("Queen", album = "Greatest Hits", songs = 9),
                names("ABBA", album = "Greatest hits", songs = 1),
            )

        assertEquals(emptySet<AlbumSpelling>(), map.albums)
    }

    @Test
    fun `accented capitals fold and accents still count`() {
        val map =
            spellings(
                names("Étienne", songs = 2),
                names("étienne", songs = 1),
                names("Beyoncé", songs = 2),
                names("Beyonce", songs = 1),
            )

        assertEquals(setOf(ArtistSpelling("étienne", "Étienne")), map.artists)
    }

    @Test
    fun `spaces around a name are ignored, for voting too`() {
        val map =
            spellings(
                names("ABBA ", album = " Gold", songs = 1),
                names("ABBA", album = "Gold", songs = 1),
                names("Abba", album = "Gold", songs = 1),
            )

        assertEquals(
            setOf(ArtistSpelling("ABBA ", "ABBA"), ArtistSpelling("Abba", "ABBA")),
            map.artists,
        )
        assertEquals(setOf(AlbumSpelling(" Gold", "ABBA", "Gold")), map.albums)
    }

    @Test
    fun `a name shown without its spaces is still found once another spelling wins`() {
        val map =
            spellings(
                names("Abba ", album = "Gold ", songs = 2),
                names("ABBA", album = "GOLD", songs = 3),
            )

        assertEquals(
            setOf(ArtistSpelling("Abba ", "ABBA"), ArtistSpelling("Abba", "ABBA")),
            map.artists,
        )
        assertEquals(
            setOf(AlbumSpelling("Gold ", "ABBA", "GOLD"), AlbumSpelling("Gold", "ABBA", "GOLD")),
            map.albums,
        )
    }

    @Test
    fun `hidden songs do not vote but still get the shown spelling`() {
        val map =
            spellings(
                names("OrelSan", songs = 1),
                names("Orelsan", songs = 9, visible = false),
            )

        assertEquals(setOf(ArtistSpelling("Orelsan", "OrelSan")), map.artists)
    }

    @Test
    fun `a song votes once per spelling it carries`() {
        val map =
            spellings(
                // Two columns, one spelling: two songs, two votes and not four.
                names("Jay-z", albumArtist = "Jay-z", songs = 2),
                names("JAY-Z", albumArtist = "Various Artists", songs = 3),
            )

        assertEquals(setOf(ArtistSpelling("Jay-z", "JAY-Z")), map.artists)
    }

    @Test
    fun `names spelled one way need no rows`() {
        val map = spellings(names("Queen", songs = 3), names("ABBA", album = "Gold", songs = 1))

        assertEquals(emptySet<ArtistSpelling>(), map.artists)
        assertEquals(emptySet<AlbumSpelling>(), map.albums)
    }

    @Test
    fun `a merge by hand moves every spelling of its variant, shown or raw`() {
        for (variant in listOf("OrelSan", "Orelsan")) {
            val alias = alias(variant, "Casseurs Flowters")
            val shown =
                shownAfter(
                    listOf(names("OrelSan", songs = 15), names("Orelsan", songs = 10)),
                    alias,
                )

            assertEquals(setOf("Casseurs Flowters"), shown.values.toSet(), "variant $variant")
        }
    }

    @Test
    fun `a merge by hand decides the spelling against the majority`() {
        val shown =
            shownAfter(
                listOf(names("OrelSan", songs = 15), names("Orelsan", songs = 10)),
                alias("OrelSan", "Orelsan"),
            )

        assertEquals(setOf("Orelsan"), shown.values.toSet())
    }

    @Test
    fun `merges into two spellings of one name end on the newest`() {
        val shown =
            shownAfter(
                listOf(names("A", songs = 1), names("B", songs = 1), names("jay-z", songs = 9)),
                alias("A", "Jay-Z", at = 1),
                alias("B", "JAY-Z", at = 2),
            )

        assertEquals(setOf("JAY-Z"), shown.values.toSet())
    }

    @Test
    fun `merges that only form a chain or a cycle once folded still settle on one name`() {
        val rows = listOf(names("A", songs = 1), names("b", songs = 1), names("C", songs = 1))

        assertEquals(
            setOf("C"),
            shownAfter(rows, alias("A", "b"), alias("B", "C")).values.toSet(),
        )
        assertEquals(
            setOf("a"),
            shownAfter(rows.take(2), alias("A", "b", at = 1), alias("B", "a", at = 2))
                .values
                .toSet(),
        )
    }

    @Test
    fun `an undone merge is ignored`() {
        val map =
            NameSpellings.of(
                listOf(names("OrelSan", songs = 15), names("Orelsan", songs = 10)),
                listOf(alias("OrelSan", "Someone").copy(deletedAt = 5)),
            )

        assertEquals(setOf(ArtistSpelling("Orelsan", "OrelSan")), map.artists)
    }

    /** #154: a page opened on the first name given by hand must still find its songs. */
    @Test
    fun `a name given by a merge is still found once a newer merge respells it`() {
        val map =
            NameSpellings.of(
                listOf(names("A", songs = 1), names("B", songs = 1)),
                listOf(alias("A", "Jay-Z", at = 1), alias("B", "JAY-Z", at = 2)),
            )

        assertEquals("JAY-Z", map.artists.associate { it.raw to it.shown }["Jay-Z"])
    }

    @Test
    fun `a name only an undone merge gave is still found under the spelling shown now`() {
        val map =
            NameSpellings.of(
                listOf(names("A", songs = 1), names("Jay-Z", songs = 1)),
                listOf(alias("A", "JAY-Z").copy(deletedAt = 5)),
            )

        assertEquals(setOf(ArtistSpelling("JAY-Z", "Jay-Z")), map.artists)
    }

    @Test
    fun `a merged name no song carries needs no row`() {
        val map =
            NameSpellings.of(
                listOf(names("A", songs = 1)),
                listOf(alias("A", "Gone").copy(deletedAt = 5), alias("Absent", "A")),
            )

        assertEquals(emptySet<ArtistSpelling>(), map.artists)
    }

    private fun spellings(vararg rows: LibraryNames) = NameSpellings.of(rows.toList(), emptyList())

    /** Raw artist to shown artist, resolved in the order `songs_resolved` does: spelling, alias. */
    private fun shownAfter(
        rows: List<LibraryNames>,
        vararg aliases: ArtistAliasEntity,
    ): Map<String, String> {
        val spelling =
            NameSpellings.of(rows, aliases.toList()).artists.associate {
                it.raw to
                    it.shown
            }
        val merged = aliases.associate { it.variant to it.canonical }
        return rows.associate { row ->
            val spelled = spelling[row.artist] ?: row.artist
            row.artist to (merged[spelled] ?: spelled)
        }
    }

    private fun alias(
        variant: String,
        canonical: String,
        at: Long = 1,
    ) = ArtistAliasEntity(variant = variant, canonical = canonical, lastModified = at)

    private fun names(
        artist: String,
        albumArtist: String = artist,
        album: String = "Album",
        songs: Int,
        visible: Boolean = true,
    ) = LibraryNames(artist, albumArtist, album, visible, songs)
}
