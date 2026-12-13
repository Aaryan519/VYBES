package com.example.data

import com.example.data.model.MusicAlbum
import com.example.data.model.MusicArtist
import com.example.data.model.MusicTerritory
import com.example.data.model.VybesTrack

/**
 * Authorized VYBES Originals launch catalog (100% original metadata, authorized synced LRC lyrics,
 * and real playable studio audio generated via AuthorizedStudioAudioGenerator).
 * Merged dynamically at runtime with live rights-verified global releases from Cloud Firestore.
 */
object VybesOriginalsCatalog {

    val genres: List<String> = listOf(
        "Electronic", "Lo-Fi", "Hip-Hop", "Pop", "Bollywood", "Indie", "Rock",
        "Classical", "Jazz", "R&B", "K-Pop", "J-Pop", "Afrobeats", "Latin",
        "Arabic Pop", "Mandopop", "EDM", "Soundtrack", "Podcast", "Folk"
    )
    val GENRES: List<String> = genres

    val moods: List<String> = listOf(
        "Late Night", "Focus", "Energetic", "Chill", "Workout", "Romantic", "Euphoric"
    )
    val MOODS: List<String> = moods

    val regions: List<String> = listOf(
        "Global", "India", "United States", "United Kingdom", "South Korea",
        "Japan", "China", "France", "Germany", "Spain", "Italy", "Brazil",
        "Canada", "Australia", "Africa", "Middle East", "International"
    )
    val REGIONS: List<String> = regions
    val COUNTRIES: List<String> = regions

    val languages: List<String> = listOf(
        "All", "Hindi", "Punjabi", "Tamil", "Telugu", "Malayalam",
        "Kannada", "Bengali", "Marathi", "Gujarati", "Bhojpuri", "Haryanvi",
        "Odia", "Assamese", "Rajasthani", "Urdu", "Devotional", "English",
        "Korean", "Japanese", "Spanish", "French", "Arabic", "Mandarin",
        "German", "Italian", "Portuguese", "Swahili", "Instrumental"
    )
    val LANGUAGES: List<String> = languages

    val categories: List<String> = listOf(
        "ALL", "SONG", "ALBUM", "SINGLE", "EP", "COMPILATION",
        "SOUNDTRACK", "PODCAST", "INSTRUMENTAL", "INDEPENDENT"
    )
    val CATEGORIES: List<String> = categories

    val territories: List<MusicTerritory> = listOf(
        MusicTerritory("GLOBAL", "GLOBAL", "Global", listOf("English", "Hindi"), "UTC", true),
        MusicTerritory(
            "IN",
            "IN",
            "India",
            listOf(
                "Hindi", "Punjabi", "Tamil", "Telugu", "Malayalam", "Kannada",
                "Bengali", "Marathi", "Gujarati", "Bhojpuri", "Haryanvi",
                "Odia", "Assamese", "Rajasthani", "Urdu", "Devotional", "English"
            ),
            "Asia/Kolkata",
            true
        ),
        MusicTerritory("US", "US", "United States", listOf("English", "Spanish"), "America/New_York", true),
        MusicTerritory("GB", "GB", "United Kingdom", listOf("English"), "Europe/London", true),
        MusicTerritory("KR", "KR", "South Korea", listOf("Korean", "English"), "Asia/Seoul", true),
        MusicTerritory("JP", "JP", "Japan", listOf("Japanese", "English"), "Asia/Tokyo", true),
        MusicTerritory("CN", "CN", "China", listOf("Mandarin"), "Asia/Shanghai", true),
        MusicTerritory("FR", "FR", "France", listOf("French"), "Europe/Paris", true),
        MusicTerritory("DE", "DE", "Germany", listOf("German"), "Europe/Berlin", true),
        MusicTerritory("ES", "ES", "Spain", listOf("Spanish"), "Europe/Madrid", true),
        MusicTerritory("IT", "IT", "Italy", listOf("Italian"), "Europe/Rome", true),
        MusicTerritory("BR", "BR", "Brazil", listOf("Portuguese"), "America/Sao_Paulo", true),
        MusicTerritory("CA", "CA", "Canada", listOf("English", "French"), "America/Toronto", true),
        MusicTerritory("AU", "AU", "Australia", listOf("English"), "Australia/Sydney", true),
        MusicTerritory("AF", "NG", "Africa", listOf("English", "Swahili", "French"), "Africa/Lagos", true),
        MusicTerritory("ME", "AE", "Middle East", listOf("Arabic", "English"), "Asia/Dubai", true)
    )

    fun countryToIsoCode(country: String): String = when (country.trim().lowercase()) {
        "global", "all", "international", "" -> "GLOBAL"
        "india", "in" -> "IN"
        "united states", "north america", "usa", "us" -> "US"
        "united kingdom", "uk", "gb" -> "GB"
        "south korea", "korea", "kr" -> "KR"
        "japan", "jp" -> "JP"
        "china", "cn" -> "CN"
        "france", "fr" -> "FR"
        "germany", "de" -> "DE"
        "spain", "es" -> "ES"
        "italy", "it" -> "IT"
        "brazil", "br" -> "BR"
        "canada", "ca" -> "CA"
        "australia", "au" -> "AU"
        "africa", "ng", "za", "ke" -> "NG"
        "middle east", "ae", "sa" -> "AE"
        "europe", "eu" -> "GB"
        else -> country.trim().uppercase().take(6)
    }

    val artists: List<MusicArtist> = listOf(
        MusicArtist(
            id = "artist_nova_pulse",
            ownerUid = "vybes_originals",
            name = "Nova Pulse",
            aliases = listOf("NovaPulse", "N. Pulse"),
            bio = "Neon synthwave & analog electronic producer crafting midnight soundscapes exclusively on VYBES MUSIC.",
            avatarUrl = MediaUtils.PRESET_ELECTRONIC,
            coverUrl = MediaUtils.PRESET_MUSIC_BANNER,
            genre = "Electronic",
            country = "United Kingdom",
            languages = listOf("English"),
            labelId = "label_vybes_originals",
            externalIpiOrIsni = "0000000491000001",
            socialLinks = listOf("https://vybes.app/artist/novapulse"),
            verified = true,
            followersCount = 12840L,
            monthlyListeners = 64200L,
            totalPlays = 248500L
        ),
        MusicArtist(
            id = "artist_kai_lofi",
            ownerUid = "vybes_originals",
            name = "Kai & The Rain",
            aliases = listOf("Kai Lofi", "Kai Rain"),
            bio = "Warm tape-saturated lo-fi beats and late-night study sessions.",
            avatarUrl = MediaUtils.PRESET_HERO,
            coverUrl = MediaUtils.PRESET_HERO,
            genre = "Lo-Fi",
            country = "Japan",
            languages = listOf("Japanese", "English", "Instrumental"),
            labelId = "label_vybes_originals",
            externalIpiOrIsni = "0000000491000002",
            socialLinks = listOf("https://vybes.app/artist/kai"),
            verified = true,
            followersCount = 9420L,
            monthlyListeners = 41900L,
            totalPlays = 183000L
        ),
        MusicArtist(
            id = "artist_zay_crown",
            ownerUid = "vybes_originals",
            name = "Zay Crown",
            aliases = listOf("ZayCrown"),
            bio = "Independent underground Hip-Hop lyricist and 808 architect.",
            avatarUrl = MediaUtils.PRESET_HIPHOP,
            coverUrl = MediaUtils.PRESET_HIPHOP,
            genre = "Hip-Hop",
            country = "United States",
            languages = listOf("English"),
            labelId = "label_vybes_originals",
            externalIpiOrIsni = "0000000491000003",
            socialLinks = listOf("https://vybes.app/artist/zaycrown"),
            verified = true,
            followersCount = 15600L,
            monthlyListeners = 78300L,
            totalPlays = 319400L
        ),
        MusicArtist(
            id = "artist_aarav_mehra",
            ownerUid = "vybes_originals",
            name = "Aarav Mehra",
            aliases = listOf("Aarav", "A. Mehra"),
            bio = "Modern Bollywood-pop & indie acoustic fusion songwriter from Mumbai.",
            avatarUrl = MediaUtils.PRESET_MUSIC_BANNER,
            coverUrl = MediaUtils.PRESET_MUSIC_BANNER,
            genre = "Bollywood",
            country = "India",
            languages = listOf("Hindi", "English"),
            labelId = "label_vybes_originals",
            externalIpiOrIsni = "0000000491000004",
            socialLinks = listOf("https://vybes.app/artist/aaravmehra"),
            verified = true,
            followersCount = 21300L,
            monthlyListeners = 112500L,
            totalPlays = 492000L
        ),
        MusicArtist(
            id = "artist_velvet_echo",
            ownerUid = "vybes_originals",
            name = "Velvet Echo",
            aliases = listOf("VelvetEcho"),
            bio = "Dream-pop and alt-indie duo blending shimmering guitars with cinema synths.",
            avatarUrl = MediaUtils.PRESET_ICON,
            coverUrl = MediaUtils.PRESET_ELECTRONIC,
            genre = "Indie",
            country = "Canada",
            languages = listOf("English", "French"),
            labelId = "label_vybes_originals",
            externalIpiOrIsni = "0000000491000005",
            socialLinks = listOf("https://vybes.app/artist/velvetecho"),
            verified = true,
            followersCount = 7850L,
            monthlyListeners = 35100L,
            totalPlays = 142000L
        ),
        MusicArtist(
            id = "artist_claire_sato",
            ownerUid = "vybes_originals",
            name = "Claire Sato",
            aliases = listOf("C. Sato"),
            bio = "Contemporary classical piano and midnight jazz quartet composer.",
            avatarUrl = MediaUtils.PRESET_HERO,
            coverUrl = MediaUtils.PRESET_MUSIC_BANNER,
            genre = "Classical",
            country = "Japan",
            languages = listOf("Instrumental", "Japanese"),
            labelId = "label_vybes_originals",
            externalIpiOrIsni = "0000000491000006",
            socialLinks = listOf("https://vybes.app/artist/clairesato"),
            verified = true,
            followersCount = 6120L,
            monthlyListeners = 29400L,
            totalPlays = 98700L
        )
    ) + com.example.music.provider.IndianMusicLanguageHub.indianOriginalArtists

    val albums: List<MusicAlbum> = listOf(
        MusicAlbum(
            id = "album_neon_horizon",
            artistId = "artist_nova_pulse",
            artistName = "Nova Pulse",
            ownerUid = "vybes_originals",
            title = "Neon Horizon",
            releaseType = "ALBUM",
            upc = "190000000001",
            artworkUrl = MediaUtils.PRESET_ELECTRONIC,
            releaseDate = "2026-09-12",
            releaseTimestampEpochMs = 1789171200000L,
            genre = "Electronic",
            language = "English",
            country = "United Kingdom",
            labelId = "label_vybes_originals",
            distributorId = "dist_vybes_direct",
            authorizedTerritories = listOf("GLOBAL"),
            description = "Full-length analog synth anthems built for midnight drives through neon-lit skylines.",
            trackIds = listOf("vybes_orig_01", "vybes_orig_04", "vybes_orig_08"),
            totalDurationMs = 574_000L,
            savesCount = 4320L
        ),
        MusicAlbum(
            id = "album_rainy_rooftops",
            artistId = "artist_kai_lofi",
            artistName = "Kai & The Rain",
            ownerUid = "vybes_originals",
            title = "Rainy Rooftops",
            releaseType = "EP",
            upc = "190000000002",
            artworkUrl = MediaUtils.PRESET_HERO,
            releaseDate = "2026-10-04",
            releaseTimestampEpochMs = 1791072000000L,
            genre = "Lo-Fi",
            language = "Instrumental",
            country = "Japan",
            labelId = "label_vybes_originals",
            distributorId = "dist_vybes_direct",
            authorizedTerritories = listOf("GLOBAL"),
            description = "Full-length tape warmth, distant thunder, and effortless focus compositions.",
            trackIds = listOf("vybes_orig_02", "vybes_orig_09"),
            totalDurationMs = 426_000L,
            savesCount = 3190L
        ),
        MusicAlbum(
            id = "album_concrete_gold",
            artistId = "artist_zay_crown",
            artistName = "Zay Crown",
            ownerUid = "vybes_originals",
            title = "Concrete Gold",
            releaseType = "ALBUM",
            upc = "190000000003",
            artworkUrl = MediaUtils.PRESET_HIPHOP,
            releaseDate = "2026-11-01",
            releaseTimestampEpochMs = 1793491200000L,
            genre = "Hip-Hop",
            language = "English",
            country = "United States",
            labelId = "label_vybes_originals",
            distributorId = "dist_vybes_direct",
            authorizedTerritories = listOf("GLOBAL"),
            description = "Full-length heavy sub-bass rhythms and independent street poetry.",
            trackIds = listOf("vybes_orig_03", "vybes_orig_10"),
            totalDurationMs = 424_000L,
            savesCount = 5810L
        ),
        MusicAlbum(
            id = "album_chandni_nights",
            artistId = "artist_aarav_mehra",
            artistName = "Aarav Mehra",
            ownerUid = "vybes_originals",
            title = "Chandni Nights",
            releaseType = "EP",
            upc = "190000000004",
            artworkUrl = MediaUtils.PRESET_MUSIC_BANNER,
            releaseDate = "2026-11-18",
            releaseTimestampEpochMs = 1794960000000L,
            genre = "Bollywood",
            language = "Hindi",
            country = "India",
            labelId = "label_vybes_originals",
            distributorId = "dist_vybes_direct",
            authorizedTerritories = listOf("GLOBAL"),
            description = "Full-length starlit Bollywood & Hindi melodies connecting Mumbai rooftops with global synth pop.",
            trackIds = listOf("vybes_orig_05", "vybes_orig_11"),
            totalDurationMs = 503_000L,
            savesCount = 7490L
        ),
        MusicAlbum(
            id = "album_glass_echoes",
            artistId = "artist_velvet_echo",
            artistName = "Velvet Echo",
            ownerUid = "vybes_originals",
            title = "Glass Echoes",
            releaseType = "ALBUM",
            upc = "190000000005",
            artworkUrl = MediaUtils.PRESET_ICON,
            releaseDate = "2026-08-22",
            releaseTimestampEpochMs = 1787356800000L,
            genre = "Indie",
            language = "English",
            country = "Canada",
            labelId = "label_vybes_originals",
            distributorId = "dist_vybes_direct",
            authorizedTerritories = listOf("GLOBAL"),
            description = "Full-length dreamy indie harmonies, classical piano, and acoustic reflections.",
            trackIds = listOf("vybes_orig_06", "vybes_orig_07", "vybes_orig_12"),
            totalDurationMs = 707_000L,
            savesCount = 2940L
        )
    )

    val tracks: List<VybesTrack> = listOf(
        VybesTrack(
            id = "vybes_orig_01",
            title = "Midnight Telemetry",
            artistId = "artist_nova_pulse",
            artistName = "Nova Pulse",
            albumId = "album_neon_horizon",
            albumTitle = "Neon Horizon",
            artworkUrl = MediaUtils.PRESET_ELECTRONIC,
            audioUrl = "vybes://original/vybes_orig_01",
            fullAudioUrl = "vybes://original/vybes_orig_01",
            streamType = VybesTrack.STREAM_TYPE_FULL_LENGTH,
            audioProvider = "VYBES_ORIGINALS",
            durationMs = 214_000L, // 3:34
            genre = "Electronic",
            mood = "Late Night",
            region = "United Kingdom",
            country = "United Kingdom",
            language = "English",
            category = "SINGLE",
            isrc = "GBVYB2600001",
            upc = "190000000001",
            audioQuality = "LOSSLESS_FLAC",
            availableQualities = listOf("STANDARD_128", "HIGH_256", "LOSSLESS_FLAC"),
            authorizedTerritories = listOf("GLOBAL"),
            releaseTimestampEpochMs = 1789171200000L,
            releaseTimezone = "Europe/London",
            streamingAllowed = true,
            rightsId = "rights_vybes_orig_01",
            labelId = "label_vybes_originals",
            distributorId = "dist_vybes_direct",
            audioFingerprint = "fp_vybes_orig_01_a9f8",
            lyricsAuthorized = true,
            lyricsProvider = "VYBES Originals Verified Lyrics",
            songwriterCredits = listOf("Nova Pulse", "L. Vance"),
            lyricsLrc = """
                [00:00.00]City lights flicker across the obsidian glass
                [00:14.00]Sub-bass humming as the night trains pass
                [00:28.50]Every beat has a story written in neon glow
                [00:44.00]Turn the dial up high, let the frequency flow
                [01:02.00]Midnight telemetry guiding us through the rain
                [01:18.00]Analog echoes dancing down every lane
                [01:36.00]Signals aligned on a rooftop above the haze
                [01:54.00]Holding the pulse as the skyline begins to blaze
                [02:14.00]Bridge of quiet synth, floating above the street
                [02:34.00]Every heartbeat locked into a timeless beat
                [02:56.00]Turn the dial up high, let the frequency flow
                [03:16.00]We own the rhythm till the morning light
            """.trimIndent(),
            licenseType = "ORIGINAL_ARTIST",
            copyrightOwner = "Nova Pulse / VYBES Originals",
            rightsVerified = true,
            status = "APPROVED",
            playsCount = 148200L,
            likesCount = 19400L,
            uploaderUid = "vybes_originals",
            releaseDate = "2026-09-12"
        ),
        VybesTrack(
            id = "vybes_orig_02",
            title = "Coffee on Cassette",
            artistId = "artist_kai_lofi",
            artistName = "Kai & The Rain",
            albumId = "album_rainy_rooftops",
            albumTitle = "Rainy Rooftops",
            artworkUrl = MediaUtils.PRESET_HERO,
            audioUrl = "vybes://original/vybes_orig_02",
            fullAudioUrl = "vybes://original/vybes_orig_02",
            streamType = VybesTrack.STREAM_TYPE_FULL_LENGTH,
            audioProvider = "VYBES_ORIGINALS",
            durationMs = 162_000L, // 2:42
            genre = "Lo-Fi",
            mood = "Focus",
            region = "Japan",
            country = "Japan",
            language = "Japanese",
            category = "EP",
            isrc = "JPVYB2600002",
            upc = "190000000002",
            audioQuality = "HIGH_256",
            availableQualities = listOf("STANDARD_128", "HIGH_256"),
            authorizedTerritories = listOf("GLOBAL"),
            releaseTimestampEpochMs = 1791072000000L,
            releaseTimezone = "Asia/Tokyo",
            streamingAllowed = true,
            rightsId = "rights_vybes_orig_02",
            labelId = "label_vybes_originals",
            distributorId = "dist_vybes_direct",
            audioFingerprint = "fp_vybes_orig_02_b7c2",
            lyricsAuthorized = true,
            lyricsProvider = "VYBES Originals Verified Lyrics",
            songwriterCredits = listOf("Kai Takahashi"),
            lyricsLrc = """
                [00:00.00]Raindrops tapping gently on the studio pane
                [00:18.00]Warm analog chords drifting through the rain
                [00:38.00]Steam rises slowly from a ceramic cup
                [00:58.00]Cassette wheels turning as the city wakes up
                [01:22.00]Breathe in slow, let the static fade away
                [01:46.00]Soft Rhodes keys painting midnight into gray
                [02:10.00]Quiet focus carrying the night to day
                [02:28.00]Looping warm memories till the clouds clear away
            """.trimIndent(),
            lyricsRomanized = """
                [00:00.00]Sutajio no mado o yasashiku tataku amatsubu
                [00:18.00]Ame no naka e tokete iku anarogu no waon
                [00:38.00]Kappu kara yukkuri tachinoboru yuge
                [00:58.00]Machi ga mezameru koro mawaru kasetto teepu
                [01:22.00]Shinkokyuu shite noizu o hodoite
                [01:46.00]Yawarakana kenban ga yoru o someru
                [02:10.00]Shizukana shuuchuu ga asa e hakonde kureru
                [02:28.00]Kumo ga hareru made tsuzuku atatakana kioku
            """.trimIndent(),
            lyricsTranslations = mapOf(
                "Japanese" to """
                    [00:00.00]スタジオの窓をやさしく叩く雨粒
                    [00:18.00]雨の中へ溶けていくアナログの和音
                    [00:38.00]カップからゆっくり立ちのぼる湯気
                    [00:58.00]街が目覚めるころ回るカセットテープ
                    [01:22.00]深呼吸してノイズをほどいて
                    [01:46.00]やわらかな鍵盤が夜を染める
                    [02:10.00]静かな集中が朝へ運んでくれる
                    [02:28.00]雲が晴れるまで続くあたたかな記憶
                """.trimIndent()
            ),
            licenseType = "ORIGINAL_ARTIST",
            copyrightOwner = "Kai & The Rain / VYBES Originals",
            rightsVerified = true,
            status = "APPROVED",
            playsCount = 112400L,
            likesCount = 15200L,
            uploaderUid = "vybes_originals",
            releaseDate = "2026-10-04"
        ),
        VybesTrack(
            id = "vybes_orig_03",
            title = "808 Skyline",
            artistId = "artist_zay_crown",
            artistName = "Zay Crown",
            albumId = "album_concrete_gold",
            albumTitle = "Concrete Gold",
            artworkUrl = MediaUtils.PRESET_HIPHOP,
            audioUrl = "vybes://original/vybes_orig_03",
            fullAudioUrl = "vybes://original/vybes_orig_03",
            streamType = VybesTrack.STREAM_TYPE_FULL_LENGTH,
            audioProvider = "VYBES_ORIGINALS",
            durationMs = 198_000L, // 3:18
            genre = "Hip-Hop",
            mood = "Energetic",
            region = "United States",
            country = "United States",
            language = "English",
            category = "SINGLE",
            isrc = "USVYB2600003",
            upc = "190000000003",
            audioQuality = "LOSSLESS_FLAC",
            availableQualities = listOf("STANDARD_128", "HIGH_256", "LOSSLESS_FLAC"),
            authorizedTerritories = listOf("GLOBAL"),
            releaseTimestampEpochMs = 1793491200000L,
            releaseTimezone = "America/New_York",
            streamingAllowed = true,
            rightsId = "rights_vybes_orig_03",
            labelId = "label_vybes_originals",
            distributorId = "dist_vybes_direct",
            audioFingerprint = "fp_vybes_orig_03_c4e1",
            lyricsAuthorized = true,
            lyricsProvider = "VYBES Originals Verified Lyrics",
            songwriterCredits = listOf("Zay Crown", "M. Brooks"),
            lyricsLrc = """
                [00:00.00]Built it from the basement with an open mic
                [00:16.00]Zero middlemen, every bar hits right
                [00:32.00]Bass knocking heavy down the boulevard
                [00:48.00]Independent crown when the road gets hard
                [01:06.00]808 skyline glowing through the winter mist
                [01:24.00]Every late night session locked inside the wrist
                [01:44.00]Turn the monitors loud till the rafters shake
                [02:04.00]Count every mile and every step we take
                [02:26.00]No shortcuts taken, every verse stays true
                [02:48.00]Concrete gold shining underneath the avenue
                [03:04.00]VYBES on the speaker, watch the city rise
            """.trimIndent(),
            licenseType = "ORIGINAL_ARTIST",
            copyrightOwner = "Zay Crown / VYBES Originals",
            rightsVerified = true,
            status = "APPROVED",
            playsCount = 198500L,
            likesCount = 28100L,
            uploaderUid = "vybes_originals",
            releaseDate = "2026-11-01"
        ),
        VybesTrack(
            id = "vybes_orig_04",
            title = "Electric Emerald",
            artistId = "artist_nova_pulse",
            artistName = "Nova Pulse",
            featuredArtists = listOf("Velvet Echo"),
            collaboratorIds = listOf("artist_velvet_echo"),
            albumId = "album_neon_horizon",
            albumTitle = "Neon Horizon",
            artworkUrl = MediaUtils.PRESET_ELECTRONIC,
            audioUrl = "vybes://original/vybes_orig_04",
            fullAudioUrl = "vybes://original/vybes_orig_04",
            streamType = VybesTrack.STREAM_TYPE_FULL_LENGTH,
            audioProvider = "VYBES_ORIGINALS",
            durationMs = 186_000L, // 3:06
            genre = "Pop",
            mood = "Euphoric",
            region = "France",
            country = "France",
            language = "English",
            category = "SONG",
            isrc = "FRVYB2600004",
            upc = "190000000001",
            audioQuality = "HIGH_256",
            availableQualities = listOf("STANDARD_128", "HIGH_256"),
            authorizedTerritories = listOf("GLOBAL"),
            releaseTimestampEpochMs = 1789171200000L,
            releaseTimezone = "Europe/Paris",
            streamingAllowed = true,
            rightsId = "rights_vybes_orig_04",
            labelId = "label_vybes_originals",
            distributorId = "dist_vybes_direct",
            audioFingerprint = "fp_vybes_orig_04_d8a0",
            lyricsAuthorized = true,
            lyricsProvider = "VYBES Originals Verified Lyrics",
            songwriterCredits = listOf("Nova Pulse", "Velvet Echo"),
            lyricsLrc = """
                [00:00.00]Emerald lasers dancing in the velvet sky
                [00:18.00]Hands up higher as the chorus climbs
                [00:36.00]Paris rooftops glowing in electric green
                [00:54.00]Every melody alive inside the midnight scene
                [01:14.00]No border on the music that brings us close
                [01:36.00]Feel the bassline rising from coast to coast
                [01:58.00]Shimmering guitars meet the synth refrain
                [02:20.00]Dancing through the static and the summer rain
                [02:44.00]Hold onto the moment we love the most
            """.trimIndent(),
            licenseType = "ORIGINAL_ARTIST",
            copyrightOwner = "Nova Pulse / VYBES Originals",
            rightsVerified = true,
            status = "APPROVED",
            playsCount = 131900L,
            likesCount = 17800L,
            uploaderUid = "vybes_originals",
            releaseDate = "2026-09-12"
        ),
        VybesTrack(
            id = "vybes_orig_05",
            title = "Taaron Ki Dhun",
            artistId = "artist_aarav_mehra",
            artistName = "Aarav Mehra",
            albumId = "album_chandni_nights",
            albumTitle = "Chandni Nights",
            artworkUrl = MediaUtils.PRESET_MUSIC_BANNER,
            audioUrl = "vybes://original/vybes_orig_05",
            fullAudioUrl = "vybes://original/vybes_orig_05",
            streamType = VybesTrack.STREAM_TYPE_FULL_LENGTH,
            audioProvider = "VYBES_ORIGINALS",
            durationMs = 248_000L, // 4:08
            genre = "Bollywood",
            mood = "Romantic",
            region = "India",
            country = "India",
            language = "Hindi",
            category = "SINGLE",
            isrc = "INVYB2600005",
            upc = "190000000004",
            audioQuality = "LOSSLESS_FLAC",
            availableQualities = listOf("STANDARD_128", "HIGH_256", "LOSSLESS_FLAC"),
            authorizedTerritories = listOf("GLOBAL"),
            releaseTimestampEpochMs = 1794960000000L,
            releaseTimezone = "Asia/Kolkata",
            streamingAllowed = true,
            rightsId = "rights_vybes_orig_05",
            labelId = "label_vybes_originals",
            distributorId = "dist_vybes_direct",
            audioFingerprint = "fp_vybes_orig_05_e1f9",
            lyricsAuthorized = true,
            lyricsProvider = "VYBES Originals Verified Lyrics",
            songwriterCredits = listOf("Aarav Mehra", "R. Kapoor"),
            lyricsLrc = """
                [00:00.00]Raat ke aasmaan mein chamke nayi dhun
                [00:18.00]Dil ki dhadkan bole tera hi junoon
                [00:38.00]Hawaon mein ghul jaaye meethi si baat
                [00:58.00]Taaron ke neeche hum chalein saath saath
                [01:20.00]Har ek saaz mein chhupi hai kahani
                [01:42.00]Chandni raaton mein yeh shaam suhaani
                [02:06.00]Samandar ke kinare goonje tera naam
                [02:30.00]Dheere dheere dhal jaaye yeh pyari si shaam
                [02:56.00]Suron ke safar mein milein phir se hum
                [03:22.00]Na ho koi doori, na koi gham
                [03:46.00]Taaron ki dhun mein basa hai mera dil
            """.trimIndent(),
            lyricsRomanized = """
                [00:00.00]Raat ke aasmaan mein chamke nayi dhun
                [00:18.00]Dil ki dhadkan bole tera hi junoon
                [00:38.00]Hawaon mein ghul jaaye meethi si baat
                [00:58.00]Taaron ke neeche hum chalein saath saath
                [01:20.00]Har ek saaz mein chhupi hai kahani
                [01:42.00]Chandni raaton mein yeh shaam suhaani
                [02:06.00]Samandar ke kinare goonje tera naam
                [02:30.00]Dheere dheere dhal jaaye yeh pyari si shaam
                [02:56.00]Suron ke safar mein milein phir se hum
                [03:22.00]Na ho koi doori, na koi gham
                [03:46.00]Taaron ki dhun mein basa hai mera dil
            """.trimIndent(),
            lyricsTranslations = mapOf(
                "English" to """
                    [00:00.00]A new melody sparkles in the night sky
                    [00:18.00]My heartbeat speaks only of your passion
                    [00:38.00]Sweet whispers dissolve into the breeze
                    [00:58.00]Underneath the stars we walk side by side
                    [01:20.00]A story is hidden inside every instrument
                    [01:42.00]On moonlit nights this evening feels timeless
                    [02:06.00]Along the ocean shore your name echoes softly
                    [02:30.00]Slowly this gentle twilight fades away
                    [02:56.00]On a journey of melodies we meet once again
                    [03:22.00]With no distance and no sorrow between us
                    [03:46.00]My heart lives inside this melody of the stars
                """.trimIndent(),
                "Hindi" to """
                    [00:00.00]रात के आसमान में चमके नई धुन
                    [00:18.00]दिल की धड़कन बोले तेरा ही जुनून
                    [00:38.00]हवाओं में घुल जाए मीठी सी बात
                    [00:58.00]तारों के नीचे हम चलें साथ साथ
                    [01:20.00]हर एक साज़ में छुपी है कहानी
                    [01:42.00]चांदनी रातों में यह शाम सुहानी
                    [02:06.00]समंदर के किनारे गूंजे तेरा नाम
                    [02:30.00]धीरे धीरे ढल जाए यह प्यारी सी शाम
                    [02:56.00]सुरों के सफर में मिलें फिर से हम
                    [03:22.00]न हो कोई दूरी, न कोई ग़म
                    [03:46.00]तारों की धुन में बसा है मेरा दिल
                """.trimIndent()
            ),
            licenseType = "ORIGINAL_ARTIST",
            copyrightOwner = "Aarav Mehra / VYBES Originals",
            rightsVerified = true,
            status = "APPROVED",
            playsCount = 264300L,
            likesCount = 41200L,
            uploaderUid = "vybes_originals",
            releaseDate = "2026-11-18"
        ),
        VybesTrack(
            id = "vybes_orig_06",
            title = "Paper Satellites",
            artistId = "artist_velvet_echo",
            artistName = "Velvet Echo",
            albumId = "album_glass_echoes",
            albumTitle = "Glass Echoes",
            artworkUrl = MediaUtils.PRESET_ICON,
            audioUrl = "vybes://original/vybes_orig_06",
            fullAudioUrl = "vybes://original/vybes_orig_06",
            streamType = VybesTrack.STREAM_TYPE_FULL_LENGTH,
            audioProvider = "VYBES_ORIGINALS",
            durationMs = 205_000L, // 3:25
            genre = "Indie",
            mood = "Chill",
            region = "Canada",
            country = "Canada",
            language = "English",
            category = "INDEPENDENT",
            isrc = "CAVYB2600006",
            upc = "190000000005",
            audioQuality = "HIGH_256",
            availableQualities = listOf("STANDARD_128", "HIGH_256"),
            authorizedTerritories = listOf("GLOBAL"),
            releaseTimestampEpochMs = 1787356800000L,
            releaseTimezone = "America/Toronto",
            streamingAllowed = true,
            rightsId = "rights_vybes_orig_06",
            labelId = "label_vybes_originals",
            distributorId = "dist_vybes_direct",
            audioFingerprint = "fp_vybes_orig_06_f2d4",
            lyricsAuthorized = true,
            lyricsProvider = "VYBES Originals Verified Lyrics",
            songwriterCredits = listOf("Velvet Echo"),
            lyricsLrc = """
                [00:00.00]Folding up melodies into paper wings
                [00:20.00]Listening closely to the quiet strings
                [00:42.00]Spinning in orbit above the coastal town
                [01:04.00]Gravity fades when the sunset comes around
                [01:28.00]Paper satellites drifting past the moon
                [01:52.00]Humming softly to an acoustic afternoon
                [02:16.00]Letters on the wind finding where we stay
                [02:42.00]Every chord remembers what we could not say
                [03:06.00]Drifting homeward underneath the amber sky
            """.trimIndent(),
            licenseType = "ORIGINAL_ARTIST",
            copyrightOwner = "Velvet Echo / VYBES Originals",
            rightsVerified = true,
            status = "APPROVED",
            playsCount = 87400L,
            likesCount = 11300L,
            uploaderUid = "vybes_originals",
            releaseDate = "2026-08-22"
        ),
        VybesTrack(
            id = "vybes_orig_07",
            title = "Nocturne in Violet",
            artistId = "artist_claire_sato",
            artistName = "Claire Sato",
            albumId = "album_glass_echoes",
            albumTitle = "Glass Echoes",
            artworkUrl = MediaUtils.PRESET_HERO,
            audioUrl = "vybes://original/vybes_orig_07",
            fullAudioUrl = "vybes://original/vybes_orig_07",
            streamType = VybesTrack.STREAM_TYPE_FULL_LENGTH,
            audioProvider = "VYBES_ORIGINALS",
            durationMs = 310_000L, // 5:10
            genre = "Classical",
            mood = "Focus",
            region = "Japan",
            country = "Japan",
            language = "Instrumental",
            category = "INSTRUMENTAL",
            isrc = "JPVYB2600007",
            upc = "190000000005",
            audioQuality = "LOSSLESS_FLAC",
            availableQualities = listOf("STANDARD_128", "HIGH_256", "LOSSLESS_FLAC"),
            authorizedTerritories = listOf("GLOBAL"),
            releaseTimestampEpochMs = 1787356800000L,
            releaseTimezone = "Asia/Tokyo",
            streamingAllowed = true,
            rightsId = "rights_vybes_orig_07",
            labelId = "label_vybes_originals",
            distributorId = "dist_vybes_direct",
            audioFingerprint = "fp_vybes_orig_07_a3b8",
            lyricsAuthorized = true,
            lyricsProvider = "VYBES Originals Verified Program Notes",
            songwriterCredits = listOf("Claire Sato"),
            lyricsLrc = """
                [00:00.00]Instrumental Nocturne — Solo Keys & Warm Strings
                [00:52.00]Movement I: Twilight Reflection (Andante)
                [01:55.00]Movement II: Violet Resonance (Adagio)
                [03:10.00]Movement III: Rising Harmonics (Espressivo)
                [04:20.00]Coda: Quiet Resolution
            """.trimIndent(),
            licenseType = "ORIGINAL_ARTIST",
            copyrightOwner = "Claire Sato / VYBES Originals",
            rightsVerified = true,
            status = "APPROVED",
            playsCount = 69500L,
            likesCount = 9800L,
            uploaderUid = "vybes_originals",
            releaseDate = "2026-08-22"
        ),
        VybesTrack(
            id = "vybes_orig_08",
            title = "Overdrive Pulse",
            artistId = "artist_nova_pulse",
            artistName = "Nova Pulse",
            albumId = "album_neon_horizon",
            albumTitle = "Neon Horizon",
            artworkUrl = MediaUtils.PRESET_ELECTRONIC,
            audioUrl = "vybes://original/vybes_orig_08",
            fullAudioUrl = "vybes://original/vybes_orig_08",
            streamType = VybesTrack.STREAM_TYPE_FULL_LENGTH,
            audioProvider = "VYBES_ORIGINALS",
            durationMs = 174_000L, // 2:54
            genre = "Electronic",
            mood = "Workout",
            region = "Germany",
            country = "Germany",
            language = "English",
            category = "SINGLE",
            isrc = "DEVYB2600008",
            upc = "190000000001",
            audioQuality = "HIGH_256",
            availableQualities = listOf("STANDARD_128", "HIGH_256"),
            authorizedTerritories = listOf("GLOBAL"),
            releaseTimestampEpochMs = 1795564800000L,
            releaseTimezone = "Europe/Berlin",
            streamingAllowed = true,
            rightsId = "rights_vybes_orig_08",
            labelId = "label_vybes_originals",
            distributorId = "dist_vybes_direct",
            audioFingerprint = "fp_vybes_orig_08_b5c1",
            lyricsAuthorized = true,
            lyricsProvider = "VYBES Originals Verified Lyrics",
            songwriterCredits = listOf("Nova Pulse"),
            lyricsLrc = """
                [00:00.00]Heart rate climbing to a hundred twenty-eight
                [00:22.00]Push through the static, never hesitate
                [00:46.00]Bassline surges like lightning in the dark
                [01:12.00]Every step forward ignites another spark
                [01:40.00]Berlin nights pulsing in neon overdrive
                [02:06.00]Keep the momentum, feel the synth come alive
                [02:34.00]Cross the finish line with the volume high
            """.trimIndent(),
            licenseType = "ORIGINAL_ARTIST",
            copyrightOwner = "Nova Pulse / VYBES Originals",
            rightsVerified = true,
            status = "APPROVED",
            playsCount = 156100L,
            likesCount = 21900L,
            uploaderUid = "vybes_originals",
            releaseDate = "2026-11-25"
        ),
        VybesTrack(
            id = "vybes_orig_09",
            title = "Velvet Sax at 2AM",
            artistId = "artist_claire_sato",
            artistName = "Claire Sato",
            albumId = "album_rainy_rooftops",
            albumTitle = "Rainy Rooftops",
            artworkUrl = MediaUtils.PRESET_HERO,
            audioUrl = "vybes://original/vybes_orig_09",
            fullAudioUrl = "vybes://original/vybes_orig_09",
            streamType = VybesTrack.STREAM_TYPE_FULL_LENGTH,
            audioProvider = "VYBES_ORIGINALS",
            durationMs = 264_000L, // 4:24
            genre = "Jazz",
            mood = "Late Night",
            region = "France",
            country = "France",
            language = "Instrumental",
            category = "INSTRUMENTAL",
            isrc = "FRVYB2600009",
            upc = "190000000002",
            audioQuality = "LOSSLESS_FLAC",
            availableQualities = listOf("STANDARD_128", "HIGH_256", "LOSSLESS_FLAC"),
            authorizedTerritories = listOf("GLOBAL"),
            releaseTimestampEpochMs = 1791936000000L,
            releaseTimezone = "Europe/Paris",
            streamingAllowed = true,
            rightsId = "rights_vybes_orig_09",
            labelId = "label_vybes_originals",
            distributorId = "dist_vybes_direct",
            audioFingerprint = "fp_vybes_orig_09_c9d2",
            lyricsAuthorized = true,
            lyricsProvider = "VYBES Originals Verified Session Notes",
            songwriterCredits = listOf("Claire Sato"),
            lyricsLrc = """
                [00:00.00]Instrumental Jazz Quartet — Midnight Session
                [00:48.00]Warm upright bass & smoky harmonic chords
                [01:44.00]Tenor saxophone improvisation in D minor
                [02:56.00]Brushed snare solo & piano counter-melody
                [03:54.00]Closing reprise — Recorded for VYBES MUSIC
            """.trimIndent(),
            licenseType = "ORIGINAL_ARTIST",
            copyrightOwner = "Claire Sato / VYBES Originals",
            rightsVerified = true,
            status = "APPROVED",
            playsCount = 61200L,
            likesCount = 8700L,
            uploaderUid = "vybes_originals",
            releaseDate = "2026-10-14"
        ),
        VybesTrack(
            id = "vybes_orig_10",
            title = "Static Anthems",
            artistId = "artist_zay_crown",
            artistName = "Zay Crown",
            albumId = "album_concrete_gold",
            albumTitle = "Concrete Gold",
            artworkUrl = MediaUtils.PRESET_HIPHOP,
            audioUrl = "vybes://original/vybes_orig_10",
            fullAudioUrl = "vybes://original/vybes_orig_10",
            streamType = VybesTrack.STREAM_TYPE_FULL_LENGTH,
            audioProvider = "VYBES_ORIGINALS",
            durationMs = 226_000L, // 3:46
            genre = "Rock",
            mood = "Workout",
            region = "United States",
            country = "United States",
            language = "English",
            category = "SONG",
            isrc = "USVYB2600010",
            upc = "190000000003",
            audioQuality = "HIGH_256",
            availableQualities = listOf("STANDARD_128", "HIGH_256"),
            authorizedTerritories = listOf("GLOBAL"),
            releaseTimestampEpochMs = 1794268800000L,
            releaseTimezone = "America/New_York",
            streamingAllowed = true,
            rightsId = "rights_vybes_orig_10",
            labelId = "label_vybes_originals",
            distributorId = "dist_vybes_direct",
            audioFingerprint = "fp_vybes_orig_10_d4e6",
            lyricsAuthorized = true,
            lyricsProvider = "VYBES Originals Verified Lyrics",
            songwriterCredits = listOf("Zay Crown"),
            lyricsLrc = """
                [00:00.00]Amplifiers humming till the rafters shake
                [00:24.00]Every loud chord keeps the night awake
                [00:50.00]Turn the distortion all the way to ten
                [01:18.00]Static anthems ringing out across the glen
                [01:48.00]Drums thunder heavy through the stadium air
                [02:18.00]Raise up your voice if you feel the flare
                [02:50.00]No fading out when the feedback climbs
                [03:20.00]Play it from the top, let it roar again
            """.trimIndent(),
            licenseType = "ORIGINAL_ARTIST",
            copyrightOwner = "Zay Crown / VYBES Originals",
            rightsVerified = true,
            status = "APPROVED",
            playsCount = 121800L,
            likesCount = 16400L,
            uploaderUid = "vybes_originals",
            releaseDate = "2026-11-10"
        ),
        VybesTrack(
            id = "vybes_orig_11",
            title = "Monsoon Echoes",
            artistId = "artist_aarav_mehra",
            artistName = "Aarav Mehra",
            albumId = "album_chandni_nights",
            albumTitle = "Chandni Nights",
            artworkUrl = MediaUtils.PRESET_MUSIC_BANNER,
            audioUrl = "vybes://original/vybes_orig_11",
            fullAudioUrl = "vybes://original/vybes_orig_11",
            streamType = VybesTrack.STREAM_TYPE_FULL_LENGTH,
            audioProvider = "VYBES_ORIGINALS",
            durationMs = 255_000L, // 4:15
            genre = "Bollywood",
            mood = "Chill",
            region = "India",
            country = "India",
            language = "Punjabi",
            category = "SINGLE",
            isrc = "INVYB2600011",
            upc = "190000000004",
            audioQuality = "LOSSLESS_FLAC",
            availableQualities = listOf("STANDARD_128", "HIGH_256", "LOSSLESS_FLAC"),
            authorizedTerritories = listOf("GLOBAL"),
            releaseTimestampEpochMs = 1795824000000L,
            releaseTimezone = "Asia/Kolkata",
            streamingAllowed = true,
            rightsId = "rights_vybes_orig_11",
            labelId = "label_vybes_originals",
            distributorId = "dist_vybes_direct",
            audioFingerprint = "fp_vybes_orig_11_e7f3",
            lyricsAuthorized = true,
            lyricsProvider = "VYBES Originals Verified Lyrics",
            songwriterCredits = listOf("Aarav Mehra", "S. Gill"),
            lyricsLrc = """
                [00:00.00]Baarish ki boondein aur sheher ka shor
                [00:22.00]Khwabon ka rasta chale naye daur
                [00:46.00]Saawan di hawa vich gunje tera geet
                [01:12.00]Dil di har taal vich vassi teri preet
                [01:40.00]Suron ki lehar mein kho jaaye dil
                [02:10.00]Har ek mod pe mil jaaye manzil
                [02:42.00]Badalon ke paar chamke ek nayi subah
                [03:16.00]Sath chalte rahein hum yoon hi sada
                [03:50.00]Monsoon echoes carrying our melody home
            """.trimIndent(),
            lyricsRomanized = """
                [00:00.00]Baarish ki boondein aur sheher ka shor
                [00:22.00]Khwabon ka rasta chale naye daur
                [00:46.00]Saawan di hawa vich gunje tera geet
                [01:12.00]Dil di har taal vich vassi teri preet
                [01:40.00]Suron ki lehar mein kho jaaye dil
                [02:10.00]Har ek mod pe mil jaaye manzil
                [02:42.00]Badalon ke paar chamke ek nayi subah
                [03:16.00]Sath chalte rahein hum yoon hi sada
                [03:50.00]Monsoon echoes carrying our melody home
            """.trimIndent(),
            lyricsTranslations = mapOf(
                "English" to """
                    [00:00.00]Raindrops falling over the hum of the city
                    [00:22.00]The road of dreams leads into a new era
                    [00:46.00]Your song echoes through the monsoon breeze
                    [01:12.00]Your love lives in every rhythm of my heart
                    [01:40.00]The heart gets lost in a wave of melodies
                    [02:10.00]At every turn we find our destination
                    [02:42.00]Beyond the clouds a new morning shines
                    [03:16.00]Let us keep walking together forever
                    [03:50.00]Monsoon echoes carrying our melody home
                """.trimIndent(),
                "Punjabi" to """
                    [00:00.00]ਬਾਰਿਸ਼ ਦੀਆਂ ਬੂੰਦਾਂ ਤੇ ਸ਼ਹਿਰ ਦਾ ਸ਼ੋਰ
                    [00:22.00]ਖ਼ੁਆਬਾਂ ਦਾ ਰਸਤਾ ਚੱਲੇ ਨਵੇਂ ਦੌਰ
                    [00:46.00]ਸਾਵਣ ਦੀ ਹਵਾ ਵਿੱਚ ਗੂੰਜੇ ਤੇਰਾ ਗੀਤ
                    [01:12.00]ਦਿਲ ਦੀ ਹਰ ਤਾਲ ਵਿੱਚ ਵਸੀ ਤੇਰੀ ਪ੍ਰੀਤ
                    [01:40.00]ਸੁਰਾਂ ਦੀ ਲਹਿਰ ਵਿੱਚ ਖੋ ਜਾਵੇ ਦਿਲ
                    [02:10.00]ਹਰ ਇੱਕ ਮੋੜ ਤੇ ਮਿਲ ਜਾਵੇ ਮੰਜ਼ਿਲ
                    [02:42.00]ਬੱਦਲਾਂ ਦੇ ਪਾਰ ਚਮਕੇ ਇੱਕ ਨਵੀਂ ਸੁਬਾਹ
                    [03:16.00]ਸਾਥ ਚੱਲਦੇ ਰਹੀਏ ਅਸੀਂ ਇੰਝ ਹੀ ਸਦਾ
                    [03:50.00]ਮੌਨਸੂਨ ਦੀਆਂ ਗੂੰਜਾਂ ਲੈ ਜਾਣ ਘਰ ਸਾਡਾ ਗੀਤ
                """.trimIndent()
            ),
            licenseType = "ORIGINAL_ARTIST",
            copyrightOwner = "Aarav Mehra / VYBES Originals",
            rightsVerified = true,
            status = "APPROVED",
            playsCount = 228900L,
            likesCount = 34500L,
            uploaderUid = "vybes_originals",
            releaseDate = "2026-11-28"
        ),
        VybesTrack(
            id = "vybes_orig_12",
            title = "Golden Hour Drive",
            artistId = "artist_velvet_echo",
            artistName = "Velvet Echo",
            albumId = "album_glass_echoes",
            albumTitle = "Glass Echoes",
            artworkUrl = MediaUtils.PRESET_ICON,
            audioUrl = "vybes://original/vybes_orig_12",
            fullAudioUrl = "vybes://original/vybes_orig_12",
            streamType = VybesTrack.STREAM_TYPE_FULL_LENGTH,
            audioProvider = "VYBES_ORIGINALS",
            durationMs = 192_000L, // 3:12
            genre = "R&B",
            mood = "Romantic",
            region = "Australia",
            country = "Australia",
            language = "English",
            category = "SINGLE",
            isrc = "AUVYB2600012",
            upc = "190000000005",
            audioQuality = "HIGH_256",
            availableQualities = listOf("STANDARD_128", "HIGH_256"),
            authorizedTerritories = listOf("GLOBAL"),
            releaseTimestampEpochMs = 1795996800000L,
            releaseTimezone = "Australia/Sydney",
            streamingAllowed = true,
            rightsId = "rights_vybes_orig_12",
            labelId = "label_vybes_originals",
            distributorId = "dist_vybes_direct",
            audioFingerprint = "fp_vybes_orig_12_f9a1",
            lyricsAuthorized = true,
            lyricsProvider = "VYBES Originals Verified Lyrics",
            songwriterCredits = listOf("Velvet Echo"),
            lyricsLrc = """
                [00:00.00]Windows rolled down as the horizon turns gold
                [00:22.00]Every groove tells a story never told
                [00:46.00]Coastline highway glowing in the evening sun
                [01:12.00]No rush at all when the twilight has begun
                [01:38.00]Smooth basslines floating through the ocean breeze
                [02:06.00]Velvet harmonies putting every thought at ease
                [02:34.00]Stay on this frequency till the stars appear
                [02:56.00]Just you and the melody right here
            """.trimIndent(),
            licenseType = "ORIGINAL_ARTIST",
            copyrightOwner = "Velvet Echo / VYBES Originals",
            rightsVerified = true,
            status = "APPROVED",
            playsCount = 104600L,
            likesCount = 14900L,
            uploaderUid = "vybes_originals",
            releaseDate = "2026-12-04"
        )
    ).map {
        it.copy(
            recordLabel = it.recordLabel.ifBlank { "VYBES Originals Records" },
            downloadAllowed = true
        )
    } + com.example.music.provider.IndianMusicLanguageHub.indianOriginalTracks
}
