package com.example

import com.example.music.provider.DeezerGlobalCatalogProvider
import com.example.music.provider.ItunesGlobalCatalogProvider
import com.example.music.provider.OwnerCatalogProvider
import com.example.music.provider.YouTubeHandoffGuard
import com.example.music.provider.PlaybackMethod
import com.example.music.provider.ProviderAvailability
import com.example.music.provider.UnifiedMusicSearchEngine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GlobalCatalogSearchTest {

    @Test
    fun `01 - iTunes global provider parses worldwide songs, upgrades HD artwork, and strictly scrubs 30s previews`() = runBlocking {
        val provider = ItunesGlobalCatalogProvider(
            httpGet = { url, _ ->
                when {
                    url.contains("entity=song") -> 200 to """
                        {
                          "resultCount": 1,
                          "results": [
                            {
                              "wrapperType": "track",
                              "kind": "song",
                              "artistId": 1498435512,
                              "collectionId": 1726548487,
                              "trackId": 1726548488,
                              "artistName": "Mitraz",
                              "collectionName": "Akhiyaan Gulaab - Single",
                              "trackName": "Akhiyaan Gulaab",
                              "trackViewUrl": "https://music.apple.com/in/album/akhiyaan-gulaab/1726548487",
                              "previewUrl": "https://audio-ssl.itunes.apple.com/itunes-assets/sample_preview.m4a",
                              "artworkUrl100": "https://is1-ssl.mzstatic.com/image/thumb/Music116/100x100bb.jpg",
                              "releaseDate": "2024-01-24T12:00:00Z",
                              "trackTimeMillis": 171026,
                              "primaryGenreName": "Bollywood"
                            }
                          ]
                        }
                    """.trimIndent()
                    url.contains("entity=album") -> 200 to """
                        {
                          "resultCount": 1,
                          "results": [
                            {
                              "collectionId": 1726548487,
                              "artistName": "Mitraz",
                              "collectionName": "Akhiyaan Gulaab - Single",
                              "artworkUrl100": "https://is1-ssl.mzstatic.com/image/thumb/Music116/100x100bb.jpg",
                              "releaseDate": "2024-01-24T12:00:00Z",
                              "primaryGenreName": "Bollywood"
                            }
                          ]
                        }
                    """.trimIndent()
                    url.contains("entity=musicArtist") -> 200 to """
                        {
                          "resultCount": 1,
                          "results": [
                            {"artistId": 1498435512, "artistName": "Mitraz", "primaryGenreName": "Bollywood"}
                          ]
                        }
                    """.trimIndent()
                    else -> 404 to "{}"
                }
            }
        )

        assertTrue(provider.isConfigured())
        val health = provider.checkHealth()
        assertEquals(ProviderAvailability.CONFIGURED, health.availability)

        val batch = provider.search("Akhiya gulab", limit = 20)
        assertEquals(1, batch.songs.size)
        assertEquals(1, batch.albums.size)
        assertEquals(1, batch.artists.size)

        val song = batch.songs.first()
        assertEquals("it_track_1726548488", song.track.id)
        assertEquals("Akhiyaan Gulaab", song.track.title)
        assertEquals("Mitraz", song.track.artistName)
        assertTrue("Artwork must upgrade to 600x600 HD", song.track.artworkUrl.contains("600x600bb"))
        assertFalse("30s preview must never be marked playable", song.playable)
        assertEquals("", song.track.audioUrl)
        assertEquals(PlaybackMethod.UNAVAILABLE, song.playbackMethod)
    }

    @Test
    fun `02 - Deezer global provider searches tracks, artists, albums, playlists and scrubs previews`() = runBlocking {
        val provider = DeezerGlobalCatalogProvider(
            httpGet = { url, _ ->
                when {
                    url.contains("/chart/0/tracks") -> 200 to """{"data":[{"id":1,"title":"Chart Hit"}]}"""
                    url.contains("/search/track") -> 200 to """
                        {
                          "data": [
                            {
                              "id": 2001,
                              "title": "Kesariya",
                              "duration": 268,
                              "link": "https://www.deezer.com/track/2001",
                              "preview": "https://cdnt-preview.dzcdn.net/api/1/preview.mp3",
                              "artist": {"id": 501, "name": "Pritam", "picture_big": "https://e-cdns-images.dzcdn.net/art.jpg"},
                              "album": {"id": 701, "title": "Brahmastra", "cover_big": "https://e-cdns-images.dzcdn.net/cov.jpg"}
                            }
                          ]
                        }
                    """.trimIndent()
                    url.contains("/search/artist") -> 200 to """
                        {"data":[{"id":501,"name":"Pritam","picture_big":"https://e-cdns-images.dzcdn.net/art.jpg","nb_fan":1200000}]}
                    """.trimIndent()
                    url.contains("/search/album") -> 200 to """
                        {"data":[{"id":701,"title":"Brahmastra","cover_big":"https://e-cdns-images.dzcdn.net/cov.jpg","artist":{"name":"Pritam"}}]}
                    """.trimIndent()
                    url.contains("/search/playlist") -> 200 to """
                        {"data":[{"id":901,"title":"Bollywood Hits","nb_tracks":40,"picture_big":"https://e-cdns-images.dzcdn.net/pl.jpg","user":{"name":"Deezer"}}]}
                    """.trimIndent()
                    url.contains("/playlist/901/tracks") -> 200 to """
                        {"data":[{"id":2001,"title":"Kesariya","duration":268,"artist":{"id":501,"name":"Pritam"},"album":{"id":701,"title":"Brahmastra"}}]}
                    """.trimIndent()
                    else -> 404 to "{}"
                }
            }
        )

        val health = provider.checkHealth()
        assertEquals(ProviderAvailability.CONFIGURED, health.availability)

        val batch = provider.search("Kesariya", limit = 20)
        assertEquals(1, batch.songs.size)
        assertEquals(1, batch.artists.size)
        assertEquals(1, batch.albums.size)
        assertEquals(1, batch.playlists.size)
        assertEquals("", batch.songs.first().track.audioUrl)
        assertFalse(batch.songs.first().playable)

        val plDetails = provider.fetchPlaylistDetails("dz_playlist_901")
        assertNotNull(plDetails)
        assertEquals(1, plDetails!!.tracks.size)
        assertEquals("dz_track_2001", plDetails.playlist.tracks.first())
    }

    @Test
    fun `03 - Unified search ranks phonetic transliteration matches like Akhiya gulab to Akhiyaan Gulaab at top`() = runBlocking {
        val itunes = ItunesGlobalCatalogProvider(
            httpGet = { url, _ ->
                if (url.contains("entity=song")) {
                    200 to """
                        {
                          "results": [
                            {
                              "wrapperType": "track",
                              "kind": "song",
                              "trackId": 1001,
                              "artistId": 10,
                              "collectionId": 20,
                              "trackName": "Akhiyaan Gulaab",
                              "artistName": "Mitraz",
                              "collectionName": "Teri Baaton Mein Aisa Uljha Jiya",
                              "artworkUrl100": "https://is1-ssl.mzstatic.com/100x100bb.jpg",
                              "trackTimeMillis": 171000
                            },
                            {
                              "wrapperType": "track",
                              "kind": "song",
                              "trackId": 1002,
                              "artistId": 11,
                              "collectionId": 21,
                              "trackName": "That Girl",
                              "artistName": "Amrinder Gill",
                              "collectionName": "Single",
                              "artworkUrl100": "https://is1-ssl.mzstatic.com/100x100bb.jpg",
                              "trackTimeMillis": 157000
                            }
                          ]
                        }
                    """.trimIndent()
                } else {
                    200 to """{"results":[]}"""
                }
            }
        )

        val engine = UnifiedMusicSearchEngine(providers = listOf(OwnerCatalogProvider(), itunes))
        val snap = engine.searchAll("Akhiya gulab")
        assertTrue(snap.combinedSongs.isNotEmpty())
        assertEquals("Akhiyaan Gulaab", snap.combinedSongs.first().track.title)
        assertEquals("A & B 'C' \"D\"", YouTubeHandoffGuard.decodeBasicHtmlEntities("A &amp; B &#39;C&#39; &quot;D&quot;"))
    }

    @Test
    fun `04 - Deezer global provider fetches zero-key worldwide chart tracks, artists, albums, and playlists`() = runBlocking {
        val provider = DeezerGlobalCatalogProvider(
            httpGet = { url, _ ->
                when {
                    url.contains("/chart/0/tracks") -> 200 to """
                        {"data":[{"id":3001,"title":"Global Hit","duration":210,"artist":{"id":10,"name":"Global Star"},"album":{"id":20,"title":"Hit Album","cover_big":"https://e-cdns-images.dzcdn.net/c.jpg"}}]}
                    """.trimIndent()
                    url.contains("/chart/0/artists") -> 200 to """
                        {"data":[{"id":10,"name":"Global Star","picture_big":"https://e-cdns-images.dzcdn.net/a.jpg","nb_fan":500000}]}
                    """.trimIndent()
                    url.contains("/chart/0/albums") -> 200 to """
                        {"data":[{"id":20,"title":"Hit Album","cover_big":"https://e-cdns-images.dzcdn.net/c.jpg","artist":{"name":"Global Star"}}]}
                    """.trimIndent()
                    url.contains("/chart/0/playlists") -> 200 to """
                        {"data":[{"id":30,"title":"Top Worldwide","nb_tracks":50,"picture_big":"https://e-cdns-images.dzcdn.net/p.jpg","user":{"name":"Deezer"}}]}
                    """.trimIndent()
                    else -> 404 to "{}"
                }
            }
        )
        val charts = provider.fetchGlobalChartsBundle(limit = 10)
        assertEquals(1, charts.trendingSongs.size)
        assertEquals("Global Hit", charts.trendingSongs.first().track.title)
        assertEquals(1, charts.popularArtists.size)
        assertEquals(1, charts.newReleases.size)
        assertEquals(1, charts.featuredPlaylists.size)
    }
}
