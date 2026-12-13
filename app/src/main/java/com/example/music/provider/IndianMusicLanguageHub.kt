package com.example.music.provider

import com.example.data.MediaUtils
import com.example.data.model.MusicArtist
import com.example.data.model.VybesTrack
import java.util.Locale

/**
 * Defines a browsable Indian music language / cultural hub inside VYBES Music.
 * Drives live Apple iTunes India (`country=IN`), Deezer, Audius, Internet Archive,
 * and VYBES Cloud/Originals catalog discovery across all major Indian languages.
 */
data class IndianLanguageProfile(
    val id: String,
    val label: String,
    val nativeScript: String,
    val subtitle: String,
    val primarySearchQuery: String,
    val featuredQueries: List<String>,
    val matchKeywords: Set<String>
) {
    val chipLabel: String
        get() = if (nativeScript.isBlank()) label else "$nativeScript $label"
}

object IndianMusicLanguageHub {

    const val ALL_ID = "All"

    val languages: List<IndianLanguageProfile> = listOf(
        IndianLanguageProfile(
            id = ALL_ID,
            label = "All Music",
            nativeScript = "",
            subtitle = "All Indian languages & global hits",
            primarySearchQuery = "Indian top songs",
            featuredQueries = listOf("Hindi Bollywood hits", "Punjabi hits", "Tamil hits", "Telugu hits"),
            matchKeywords = emptySet()
        ),
        IndianLanguageProfile(
            id = "Hindi",
            label = "Hindi",
            nativeScript = "हिन्दी",
            subtitle = "Bollywood, Indie Hindi & Romantic",
            primarySearchQuery = "Hindi Bollywood songs",
            featuredQueries = listOf("Arijit Singh", "Shreya Ghoshal", "Pritam Bollywood", "Hindi Indie"),
            matchKeywords = setOf("hindi", "bollywood", "desi", "hindustani")
        ),
        IndianLanguageProfile(
            id = "Punjabi",
            label = "Punjabi",
            nativeScript = "ਪੰਜਾਬੀ",
            subtitle = "Punjabi Pop, Bhangra & Hip-Hop",
            primarySearchQuery = "Punjabi songs",
            featuredQueries = listOf("Diljit Dosanjh", "Karan Aujla", "AP Dhillon", "Shubh Punjabi"),
            matchKeywords = setOf("punjabi", "bhangra", "punjab")
        ),
        IndianLanguageProfile(
            id = "Tamil",
            label = "Tamil",
            nativeScript = "தமிழ்",
            subtitle = "Kollywood, Melody & Tamil Indie",
            primarySearchQuery = "Tamil songs",
            featuredQueries = listOf("Anirudh Ravichander", "A R Rahman Tamil", "Yuvan Shankar Raja", "Sid Sriram Tamil"),
            matchKeywords = setOf("tamil", "kollywood", "chennai")
        ),
        IndianLanguageProfile(
            id = "Telugu",
            label = "Telugu",
            nativeScript = "తెలుగు",
            subtitle = "Tollywood, Mass Beats & Melodies",
            primarySearchQuery = "Telugu songs",
            featuredQueries = listOf("Devi Sri Prasad", "Thaman S Telugu", "Sid Sriram Telugu", "Anirudh Telugu"),
            matchKeywords = setOf("telugu", "tollywood", "hyderabad")
        ),
        IndianLanguageProfile(
            id = "Malayalam",
            label = "Malayalam",
            nativeScript = "മലയാളം",
            subtitle = "Mollywood, Acoustic & Indie Kerala",
            primarySearchQuery = "Malayalam songs",
            featuredQueries = listOf("Sushin Shyam", "Vineeth Sreenivasan", "K S Chithra Malayalam", "Hesham Abdul Wahab"),
            matchKeywords = setOf("malayalam", "mollywood", "kerala")
        ),
        IndianLanguageProfile(
            id = "Kannada",
            label = "Kannada",
            nativeScript = "ಕನ್ನಡ",
            subtitle = "Sandalwood, Folk & Bengaluru Indie",
            primarySearchQuery = "Kannada songs",
            featuredQueries = listOf("Sanjith Hegde", "Vijay Prakash Kannada", "Arjun Janya", "Raghu Dixit"),
            matchKeywords = setOf("kannada", "sandalwood", "bengaluru", "karnataka")
        ),
        IndianLanguageProfile(
            id = "Bengali",
            label = "Bengali",
            nativeScript = "বাংলা",
            subtitle = "Bangla Modern, Folk & Rabindra Sangeet",
            primarySearchQuery = "Bengali songs",
            featuredQueries = listOf("Anupam Roy", "Arijit Singh Bengali", "Shreya Ghoshal Bengali", "Rabindra Sangeet"),
            matchKeywords = setOf("bengali", "bangla", "kolkata", "rabindra")
        ),
        IndianLanguageProfile(
            id = "Marathi",
            label = "Marathi",
            nativeScript = "मराठी",
            subtitle = "Marathi Cinema, Lavani & Indie",
            primarySearchQuery = "Marathi songs",
            featuredQueries = listOf("Ajay Atul Marathi", "Avadhoot Gupte", "Shankar Mahadevan Marathi", "Marathi hits"),
            matchKeywords = setOf("marathi", "maharashtra", "lavani")
        ),
        IndianLanguageProfile(
            id = "Gujarati",
            label = "Gujarati",
            nativeScript = "ગુજરાતી",
            subtitle = "Garba, Folk & Urban Gujarati",
            primarySearchQuery = "Gujarati songs",
            featuredQueries = listOf("Aditya Gadhvi", "Jigardan Gadhavi", "Kinjal Dave", "Gujarati Garba"),
            matchKeywords = setOf("gujarati", "garba", "gujarat")
        ),
        IndianLanguageProfile(
            id = "Bhojpuri",
            label = "Bhojpuri",
            nativeScript = "भोजपुरी",
            subtitle = "Bhojpuri Chartbusters & Folk",
            primarySearchQuery = "Bhojpuri songs",
            featuredQueries = listOf("Pawan Singh Bhojpuri", "Khesari Lal Yadav", "Shilpi Raj", "Bhojpuri hits"),
            matchKeywords = setOf("bhojpuri", "bihar")
        ),
        IndianLanguageProfile(
            id = "Haryanvi",
            label = "Haryanvi",
            nativeScript = "हरियाणवी",
            subtitle = "Haryanvi Pop, Folk & Beats",
            primarySearchQuery = "Haryanvi songs",
            featuredQueries = listOf("Masoom Sharma", "Renuka Panwar", "Dhanda Nyoliwala", "Haryanvi hits"),
            matchKeywords = setOf("haryanvi", "haryana")
        ),
        IndianLanguageProfile(
            id = "Odia",
            label = "Odia",
            nativeScript = "ଓଡ଼ିଆ",
            subtitle = "Ollywood, Romantic & Sambalpuri",
            primarySearchQuery = "Odia songs",
            featuredQueries = listOf("Humane Sagar", "Asima Panda", "Mantu Chhuria", "Sambalpuri songs"),
            matchKeywords = setOf("odia", "oriya", "ollywood", "sambalpuri", "odisha")
        ),
        IndianLanguageProfile(
            id = "Assamese",
            label = "Assamese",
            nativeScript = "অসমীয়া",
            subtitle = "Assamese Indie, Bihu & Melodies",
            primarySearchQuery = "Assamese songs",
            featuredQueries = listOf("Zubeen Garg", "Papon Assamese", "Shankuraj Konwar", "Assamese Bihu"),
            matchKeywords = setOf("assamese", "bihu", "assam")
        ),
        IndianLanguageProfile(
            id = "Rajasthani",
            label = "Rajasthani",
            nativeScript = "राजस्थानी",
            subtitle = "Marwari Folk, Manganiyar & Fusion",
            primarySearchQuery = "Rajasthani folk songs",
            featuredQueries = listOf("Mame Khan", "Swaroop Khan", "Rajasthani Marwari songs"),
            matchKeywords = setOf("rajasthani", "marwari", "rajasthan", "manganiyar")
        ),
        IndianLanguageProfile(
            id = "Urdu",
            label = "Urdu & Sufi",
            nativeScript = "اردو",
            subtitle = "Ghazal, Qawwali & Soulful Sufi",
            primarySearchQuery = "Urdu Ghazal Sufi songs",
            featuredQueries = listOf("Rahat Fateh Ali Khan", "Nusrat Fateh Ali Khan", "Jagjit Singh Ghazal", "Sufi Qawwali"),
            matchKeywords = setOf("urdu", "sufi", "ghazal", "qawwali")
        ),
        IndianLanguageProfile(
            id = "Devotional",
            label = "Devotional & Classical",
            nativeScript = "भक्ति",
            subtitle = "Bhajan, Mantra, Carnatic & Hindustani",
            primarySearchQuery = "Indian Devotional Bhajan Classical",
            featuredQueries = listOf("Hindi Bhajan", "Hindustani Classical Sitar", "Carnatic Classical", "Sanskrit Mantra"),
            matchKeywords = setOf("devotional", "bhajan", "mantra", "sanskrit", "classical", "carnatic", "hindustani", "aarti")
        )
    )

    val indianOnlyLanguages: List<IndianLanguageProfile>
        get() = languages.filter { it.id != ALL_ID }

    fun findById(id: String): IndianLanguageProfile =
        languages.firstOrNull { it.id.equals(id.trim(), ignoreCase = true) } ?: languages.first()

    fun matchesTrack(track: VybesTrack, languageId: String): Boolean {
        if (languageId.equals(ALL_ID, ignoreCase = true) || languageId.isBlank()) return true
        val profile = findById(languageId)
        val lang = track.language.lowercase(Locale.US)
        val genre = track.genre.lowercase(Locale.US)
        val title = track.title.lowercase(Locale.US)
        val album = track.albumTitle.lowercase(Locale.US)
        val artist = track.artistName.lowercase(Locale.US)
        if (lang == profile.id.lowercase(Locale.US)) return true
        return profile.matchKeywords.any { kw ->
            lang.contains(kw) || genre.contains(kw) || title.contains(kw) || album.contains(kw) || artist.contains(kw)
        }
    }

    /**
     * Instant-playable VYBES Originals Indian artists covering regional languages across India.
     */
    val indianOriginalArtists: List<MusicArtist> = listOf(
        MusicArtist(
            id = "artist_gurpreet_dhol",
            ownerUid = "vybes_originals",
            name = "Gurpreet Gill",
            bio = "Modern Punjabi pop & bhangra groove producer from Chandigarh.",
            avatarUrl = MediaUtils.PRESET_HIPHOP,
            coverUrl = MediaUtils.PRESET_MUSIC_BANNER,
            genre = "Punjabi",
            country = "India",
            languages = listOf("Punjabi", "Hindi"),
            verified = true,
            followersCount = 19400L,
            monthlyListeners = 96500L,
            totalPlays = 412000L
        ),
        MusicArtist(
            id = "artist_karthik_nair",
            ownerUid = "vybes_originals",
            name = "Karthik & Kavya",
            bio = "South Indian acoustic, Kollywood & Mollywood melody duo.",
            avatarUrl = MediaUtils.PRESET_MUSIC_BANNER,
            coverUrl = MediaUtils.PRESET_ELECTRONIC,
            genre = "Tamil",
            country = "India",
            languages = listOf("Tamil", "Telugu", "Malayalam", "Kannada"),
            verified = true,
            followersCount = 18200L,
            monthlyListeners = 88400L,
            totalPlays = 376000L
        ),
        MusicArtist(
            id = "artist_rituparna_sen",
            ownerUid = "vybes_originals",
            name = "Rituparna Sen",
            bio = "Contemporary Bangla, Odia & Assamese folk-fusion vocalist.",
            avatarUrl = MediaUtils.PRESET_HERO,
            coverUrl = MediaUtils.PRESET_MUSIC_BANNER,
            genre = "Bengali",
            country = "India",
            languages = listOf("Bengali", "Odia", "Assamese"),
            verified = true,
            followersCount = 13600L,
            monthlyListeners = 62100L,
            totalPlays = 259000L
        ),
        MusicArtist(
            id = "artist_devika_deshmukh",
            ownerUid = "vybes_originals",
            name = "Devika Deshmukh",
            bio = "Marathi, Gujarati & Rajasthani folk-electronic composer.",
            avatarUrl = MediaUtils.PRESET_ICON,
            coverUrl = MediaUtils.PRESET_MUSIC_BANNER,
            genre = "Marathi",
            country = "India",
            languages = listOf("Marathi", "Gujarati", "Rajasthani"),
            verified = true,
            followersCount = 14900L,
            monthlyListeners = 71800L,
            totalPlays = 294000L
        ),
        MusicArtist(
            id = "artist_rajan_folk_collective",
            ownerUid = "vybes_originals",
            name = "Rajan Folk Collective",
            bio = "North Indian Bhojpuri, Haryanvi, Sufi & Devotional studio ensemble.",
            avatarUrl = MediaUtils.PRESET_ELECTRONIC,
            coverUrl = MediaUtils.PRESET_HERO,
            genre = "Folk",
            country = "India",
            languages = listOf("Bhojpuri", "Haryanvi", "Urdu", "Devotional", "Hindi"),
            verified = true,
            followersCount = 16500L,
            monthlyListeners = 83900L,
            totalPlays = 341000L
        )
    )

    private fun buildIndianOriginal(
        id: String,
        title: String,
        artistId: String,
        artistName: String,
        albumTitle: String,
        genre: String,
        mood: String,
        language: String,
        durationMs: Long,
        artworkUrl: String,
        isrc: String,
        lyricsLrc: String,
        plays: Long,
        likes: Long
    ): VybesTrack = VybesTrack(
        id = id,
        title = title,
        artistId = artistId,
        artistName = artistName,
        albumId = "album_india_originals_${language.lowercase(Locale.US)}",
        albumTitle = albumTitle,
        artworkUrl = artworkUrl,
        audioUrl = "vybes://original/$id",
        fullAudioUrl = "vybes://original/$id",
        streamType = VybesTrack.STREAM_TYPE_FULL_LENGTH,
        audioProvider = "VYBES_ORIGINALS",
        durationMs = durationMs,
        genre = genre,
        mood = mood,
        region = "India",
        country = "India",
        language = language,
        category = "SINGLE",
        isrc = isrc,
        audioQuality = "HIGH_256",
        availableQualities = listOf("STANDARD_128", "HIGH_256"),
        authorizedTerritories = listOf("GLOBAL"),
        releaseTimezone = "Asia/Kolkata",
        streamingAllowed = true,
        downloadAllowed = true,
        rightsId = "rights_$id",
        labelId = "label_vybes_originals",
        recordLabel = "VYBES India Originals",
        distributorId = "dist_vybes_direct",
        lyricsAuthorized = true,
        lyricsProvider = "VYBES Originals Verified Lyrics",
        songwriterCredits = listOf(artistName),
        lyricsLrc = lyricsLrc,
        licenseType = "ORIGINAL_ARTIST",
        copyrightOwner = "$artistName / VYBES India Originals",
        rightsVerified = true,
        status = "APPROVED",
        playsCount = plays,
        likesCount = likes,
        uploaderUid = "vybes_originals",
        releaseDate = "2026-12-06"
    )

    /**
     * 15 authentic instant-playable Indian originals — guaranteeing every Indian language hub
     * (Punjabi, Tamil, Telugu, Malayalam, Kannada, Bengali, Marathi, Gujarati, Bhojpuri,
     * Haryanvi, Odia, Assamese, Rajasthani, Urdu/Sufi, Devotional/Classical) plays immediately
     * in full length alongside Hindi/Bollywood (`vybes_orig_11`) and live India cloud catalogs.
     */
    val indianOriginalTracks: List<VybesTrack> = listOf(
        buildIndianOriginal(
            id = "vybes_orig_in_01",
            title = "Amritsar Midnight Vibe",
            artistId = "artist_gurpreet_dhol",
            artistName = "Gurpreet Gill",
            albumTitle = "Punjab Nights",
            genre = "Punjabi",
            mood = "Energetic",
            language = "Punjabi",
            durationMs = 204_000L,
            artworkUrl = MediaUtils.PRESET_HIPHOP,
            isrc = "INVYB2600101",
            lyricsLrc = "[00:00.00]Raat di hawa vich dhol di goonj\n[00:30.00]Amritsar shehar vich chamke sitaare\n[01:05.00]Dil di dhadkan naal chalde ne saaz",
            plays = 198400L,
            likes = 29400L
        ),
        buildIndianOriginal(
            id = "vybes_orig_in_02",
            title = "Marina Breeze (Chennai Dawn)",
            artistId = "artist_karthik_nair",
            artistName = "Karthik & Kavya",
            albumTitle = "Kollywood Acoustics",
            genre = "Tamil",
            mood = "Romantic",
            language = "Tamil",
            durationMs = 222_000L,
            artworkUrl = MediaUtils.PRESET_MUSIC_BANNER,
            isrc = "INVYB2600102",
            lyricsLrc = "[00:00.00]Kadal kaatril ketkum iniya isai\n[00:32.00]Vaanam engum minnum pudhiya oli\n[01:10.00]Nenjil niraindha tamil paadal",
            plays = 186200L,
            likes = 27900L
        ),
        buildIndianOriginal(
            id = "vybes_orig_in_03",
            title = "Charminar Twilight",
            artistId = "artist_karthik_nair",
            artistName = "Karthik & Kavya",
            albumTitle = "Deccan Melodies",
            genre = "Telugu",
            mood = "Upbeat",
            language = "Telugu",
            durationMs = 216_000L,
            artworkUrl = MediaUtils.PRESET_ELECTRONIC,
            isrc = "INVYB2600103",
            lyricsLrc = "[00:00.00]Sangeetham ponguthunna sandhya vela\n[00:34.00]Manasulo moguthunna madhura geetham\n[01:08.00]Prathi adugu lo oka kotha swaram",
            plays = 179500L,
            likes = 26100L
        ),
        buildIndianOriginal(
            id = "vybes_orig_in_04",
            title = "Backwater Rain (Kochi Lullaby)",
            artistId = "artist_karthik_nair",
            artistName = "Karthik & Kavya",
            albumTitle = "Malabar Mist",
            genre = "Malayalam",
            mood = "Chill",
            language = "Malayalam",
            durationMs = 234_000L,
            artworkUrl = MediaUtils.PRESET_HERO,
            isrc = "INVYB2600104",
            lyricsLrc = "[00:00.00]Mazhathullikal paadum raagam\n[00:36.00]Kaayal theerathu kulir kaattu\n[01:12.00]Hrudayathil ozhukum sangeetham",
            plays = 152800L,
            likes = 22400L
        ),
        buildIndianOriginal(
            id = "vybes_orig_in_05",
            title = "Bengaluru Raindrop Groove",
            artistId = "artist_karthik_nair",
            artistName = "Karthik & Kavya",
            albumTitle = "Namma Indie",
            genre = "Kannada",
            mood = "Focus",
            language = "Kannada",
            durationMs = 208_000L,
            artworkUrl = MediaUtils.PRESET_ICON,
            isrc = "INVYB2600105",
            lyricsLrc = "[00:00.00]Maleya haniyalli hosa sangeetha\n[00:30.00]Bengaluru sanjege madhura raaga\n[01:04.00]Manadalli moodida kanasina haadu",
            plays = 148300L,
            likes = 21700L
        ),
        buildIndianOriginal(
            id = "vybes_orig_in_06",
            title = "Hooghly Evening (Kolkata Echoes)",
            artistId = "artist_rituparna_sen",
            artistName = "Rituparna Sen",
            albumTitle = "Bangla Twilight",
            genre = "Bengali",
            mood = "Romantic",
            language = "Bengali",
            durationMs = 228_000L,
            artworkUrl = MediaUtils.PRESET_HERO,
            isrc = "INVYB2600106",
            lyricsLrc = "[00:00.00]Sondhya belar haoway bheshe ashe gaan\n[00:35.00]Nodir tire jege othe notun sur\n[01:10.00]Moner majhe baje banglar taan",
            plays = 141900L,
            likes = 20800L
        ),
        buildIndianOriginal(
            id = "vybes_orig_in_07",
            title = "Sahyadri Sunrise",
            artistId = "artist_devika_deshmukh",
            artistName = "Devika Deshmukh",
            albumTitle = "Marathi Horizon",
            genre = "Marathi",
            mood = "Euphoric",
            language = "Marathi",
            durationMs = 212_000L,
            artworkUrl = MediaUtils.PRESET_MUSIC_BANNER,
            isrc = "INVYB2600107",
            lyricsLrc = "[00:00.00]Sahyadrichya shikharavar navya pahatecha soor\n[00:32.00]Manat umalto marathi geetancha anand\n[01:06.00]Har ek shwasat bharlela sangeet",
            plays = 139400L,
            likes = 19900L
        ),
        buildIndianOriginal(
            id = "vybes_orig_in_08",
            title = "Navratri Starlight Garba",
            artistId = "artist_devika_deshmukh",
            artistName = "Devika Deshmukh",
            albumTitle = "Gujarat Rhythm",
            genre = "Gujarati",
            mood = "Energetic",
            language = "Gujarati",
            durationMs = 198_000L,
            artworkUrl = MediaUtils.PRESET_ELECTRONIC,
            isrc = "INVYB2600108",
            lyricsLrc = "[00:00.00]Dhol na taale ghoome chhe raat\n[00:28.00]Chandni niche garba no umang\n[01:00.00]Rangilo gujarat ne madhur sangeet",
            plays = 136700L,
            likes = 19300L
        ),
        buildIndianOriginal(
            id = "vybes_orig_in_09",
            title = "Ganga Kinare Beats",
            artistId = "artist_rajan_folk_collective",
            artistName = "Rajan Folk Collective",
            albumTitle = "Purvanchal Pulse",
            genre = "Bhojpuri",
            mood = "Energetic",
            language = "Bhojpuri",
            durationMs = 196_000L,
            artworkUrl = MediaUtils.PRESET_HIPHOP,
            isrc = "INVYB2600109",
            lyricsLrc = "[00:00.00]Ganga kinare baje madhur dholak taan\n[00:30.00]Purvaiya hawa sang jhoome sab gaanv\n[01:02.00]Bhojpuri sur mein khile dil ke saaj",
            plays = 164200L,
            likes = 24600L
        ),
        buildIndianOriginal(
            id = "vybes_orig_in_10",
            title = "Desi Highway Bass",
            artistId = "artist_rajan_folk_collective",
            artistName = "Rajan Folk Collective",
            albumTitle = "Haryana Drive",
            genre = "Haryanvi",
            mood = "Workout",
            language = "Haryanvi",
            durationMs = 190_000L,
            artworkUrl = MediaUtils.PRESET_HIPHOP,
            isrc = "INVYB2600110",
            lyricsLrc = "[00:00.00]Highway pe baje desi beat zor se\n[00:28.00]Haryanvi swag aur dhol ka shor\n[00:58.00]Raat bhar chale yeh yaaron ka daur",
            plays = 158900L,
            likes = 23500L
        ),
        buildIndianOriginal(
            id = "vybes_orig_in_11",
            title = "Konark Golden Tide",
            artistId = "artist_rituparna_sen",
            artistName = "Rituparna Sen",
            albumTitle = "Utkal Melodies",
            genre = "Odia",
            mood = "Chill",
            language = "Odia",
            durationMs = 214_000L,
            artworkUrl = MediaUtils.PRESET_ICON,
            isrc = "INVYB2600111",
            lyricsLrc = "[00:00.00]Sagara tire bhasuchi odia sura\n[00:32.00]Konarka surya kirana re nua geeta\n[01:06.00]Mana ku chhuin jae madhura swara",
            plays = 112400L,
            likes = 16200L
        ),
        buildIndianOriginal(
            id = "vybes_orig_in_12",
            title = "Brahmaputra Bihu Breeze",
            artistId = "artist_rituparna_sen",
            artistName = "Rituparna Sen",
            albumTitle = "Northeast Horizon",
            genre = "Assamese",
            mood = "Upbeat",
            language = "Assamese",
            durationMs = 206_000L,
            artworkUrl = MediaUtils.PRESET_HERO,
            isrc = "INVYB2600112",
            lyricsLrc = "[00:00.00]Brahmaputrar paarot baje pepa dhol\n[00:30.00]Bohag bihur botahot axomiya gaan\n[01:04.00]Monor majot jilikise notun praan",
            plays = 109800L,
            likes = 15800L
        ),
        buildIndianOriginal(
            id = "vybes_orig_in_13",
            title = "Thar Desert Moon",
            artistId = "artist_devika_deshmukh",
            artistName = "Devika Deshmukh",
            albumTitle = "Padharo Folk Sessions",
            genre = "Rajasthani",
            mood = "Late Night",
            language = "Rajasthani",
            durationMs = 224_000L,
            artworkUrl = MediaUtils.PRESET_MUSIC_BANNER,
            isrc = "INVYB2600113",
            lyricsLrc = "[00:00.00]Kesariya dharti pe chamke chaandni raat\n[00:34.00]Sarangi ke sur mein goonje mharo desh\n[01:08.00]Marwari lok geet ki meethi baarish",
            plays = 118600L,
            likes = 17100L
        ),
        buildIndianOriginal(
            id = "vybes_orig_in_14",
            title = "Mehfil-e-Sufi (Midnight Ghazal)",
            artistId = "artist_rajan_folk_collective",
            artistName = "Rajan Folk Collective",
            albumTitle = "Sufi Noor",
            genre = "Sufi",
            mood = "Late Night",
            language = "Urdu",
            durationMs = 246_000L,
            artworkUrl = MediaUtils.PRESET_HERO,
            isrc = "INVYB2600114",
            lyricsLrc = "[00:00.00]Khamosh raaton mein roshan hai noor\n[00:38.00]Sufi suron mein basa hai sukoon\n[01:18.00]Har dil ki sada ban gayi hai ghazal",
            plays = 144500L,
            likes = 21900L
        ),
        buildIndianOriginal(
            id = "vybes_orig_in_15",
            title = "Raag Yaman Morning Prayer",
            artistId = "artist_rajan_folk_collective",
            artistName = "Rajan Folk Collective",
            albumTitle = "Sacred Dawn",
            genre = "Devotional",
            mood = "Focus",
            language = "Devotional",
            durationMs = 258_000L,
            artworkUrl = MediaUtils.PRESET_ICON,
            isrc = "INVYB2600115",
            lyricsLrc = "[00:00.00]Pratah kaal ki shanti mein goonje raag yaman\n[00:40.00]Bhakti aur sur ka pavitra sangam\n[01:22.00]Man ko mile anant shanti aur prakash",
            plays = 162300L,
            likes = 25400L
        )
    )
}
