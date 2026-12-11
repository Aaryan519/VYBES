package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.example.data.instagram.EncryptedMigrationState
import com.example.data.instagram.InstagramArchiveSecurityScanner
import com.example.data.instagram.InstagramExportParser
import com.example.data.instagram.InstagramMigrationEngine
import com.example.data.instagram.InstagramMigrationStore
import com.example.data.instagram.InstagramRateLimiter
import com.example.data.instagram.InstagramTokenVault
import com.example.data.instagram.SecurityScanOutcome
import com.example.data.instagram.ZipSecurityPolicy
import com.example.data.model.ImportedConversation
import com.example.data.model.ImportedMedia
import com.example.data.model.InstagramCategoryType
import com.example.data.model.InstagramMigration
import com.example.data.model.MigrationAuditLog
import com.example.data.model.MigrationCategory
import com.example.data.model.MigrationError
import com.example.data.model.MigrationFile
import com.example.data.model.MigrationJob
import com.example.data.model.MigrationLiveProgress
import com.example.data.model.MigrationPipelineStage
import com.example.data.model.MigrationRecord
import com.example.data.model.OwnershipVerificationStatus
import com.example.data.model.UserProfile
import com.example.ui.screens.InstagramArchivePreviewSection
import com.example.ui.screens.InstagramMigrationDashboardCard
import com.example.ui.theme.VybesTheme
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class InstagramIntegrationAndMigrationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    // =========================================================================
    // ENCRYPTED MIGRATION VAULT & RATE LIMITER TESTS
    // =========================================================================

    @Test
    fun encryptedMigrationVault_storesReadsWipes_andRateLimiterProtectsUploads() {
        val vault = InstagramTokenVault(context)
        vault.clearAll()
        assertNull(vault.readEncryptedMigrationState())

        val state = EncryptedMigrationState(
            instagramUsername = "aryan_ig",
            archiveSha256 = InstagramTokenVault.sha256Hex("sample_archive"),
            lastJobId = "igjob_abc123",
            updatedAtEpochMs = 1715900000000L
        )
        val fp = vault.encryptAndStoreMigrationState(state)
        assertEquals(16, fp.length)

        val restored = vault.readEncryptedMigrationState()
        assertNotNull(restored)
        assertEquals("aryan_ig", restored!!.instagramUsername)
        assertEquals(state.archiveSha256, restored.archiveSha256)
        assertEquals("igjob_abc123", restored.lastJobId)
        assertEquals(1715900000000L, restored.updatedAtEpochMs)

        vault.clearAll()
        assertNull(vault.readEncryptedMigrationState())

        val limiter = InstagramRateLimiter(maxRequests = 2, windowMs = 60_000L)
        assertTrue(limiter.tryAcquire("user_a", nowMs = 1000L))
        assertTrue(limiter.tryAcquire("user_a", nowMs = 2000L))
        assertFalse(limiter.tryAcquire("user_a", nowMs = 3000L))
        assertTrue(limiter.remainingWaitSeconds("user_a", nowMs = 3000L) > 0L)
    }

    // =========================================================================
    // SECURITY TESTS (ZIP SLIP, ZIP BOMB, MALWARE, CORRUPTED)
    // =========================================================================

    @Test
    fun securityScanner_blocksCorruptedNonZip_pathTraversal_zipBomb_andMalware() {
        val scanner = InstagramArchiveSecurityScanner(
            ZipSecurityPolicy(
                maxArchiveSizeBytes = 1024 * 1024,
                maxUncompressedTotalBytes = 256 * 1024,
                maxSingleEntryBytes = 128 * 1024,
                maxEntryCount = 10
            )
        )
        val tempDir = File(context.cacheDir, "ig_sec_tests_${System.nanoTime()}").apply { mkdirs() }

        // 1. Invalid extension
        val badExt = scanner.extractAndScanZip(
            ByteArrayInputStream("not a zip".toByteArray()),
            tempDir, "u1", "j_ext", "export.tar.gz"
        )
        assertTrue(badExt is SecurityScanOutcome.Blocked)
        assertEquals("INVALID_FILE_EXTENSION", (badExt as SecurityScanOutcome.Blocked).errorCode)

        // 2. Corrupted / non-ZIP file with .zip extension
        val nonZip = scanner.extractAndScanZip(
            ByteArrayInputStream("RANDOM_GARBAGE_BYTES".toByteArray()),
            tempDir, "u1", "j_corrupt", "fake.zip"
        )
        assertTrue(nonZip is SecurityScanOutcome.Blocked)
        assertEquals("CORRUPTED_OR_NON_ZIP", (nonZip as SecurityScanOutcome.Blocked).errorCode)

        // 3. ZIP Path Traversal (Zip Slip)
        val slipZip = buildZipBytes(
            mapOf("../../evil_overwrite.json" to "{\"pwn\":true}".toByteArray())
        )
        val slipResult = scanner.extractAndScanZip(
            ByteArrayInputStream(slipZip),
            tempDir, "u1", "j_slip", "slip.zip"
        )
        assertTrue(slipResult is SecurityScanOutcome.Blocked)
        assertEquals("ZIP_PATH_TRAVERSAL", (slipResult as SecurityScanOutcome.Blocked).errorCode)

        // 4. Zip Bomb (entry count limit > 10)
        val manyEntries = (1..15).associate { "file_$it.json" to "{}".toByteArray() }
        val bombCountResult = scanner.extractAndScanZip(
            ByteArrayInputStream(buildZipBytes(manyEntries)),
            tempDir, "u1", "j_bomb_cnt", "bomb.zip"
        )
        assertTrue(bombCountResult is SecurityScanOutcome.Blocked)
        assertEquals("ZIP_BOMB_ENTRY_LIMIT", (bombCountResult as SecurityScanOutcome.Blocked).errorCode)

        // 5. Malware: blocked .apk, disguised ELF binary named .jpg, and <script> payload
        val malwareZip = buildZipBytes(
            mapOf(
                "payload.apk" to byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x00),
                "media/posts/fake_photo.jpg" to byteArrayOf(0x7F, 0x45, 0x4C, 0x46, 0x02, 0x01),
                "your_instagram_activity/comments/post_comments_1.json" to "<script>alert(1)</script>".toByteArray(),
                "personal_information/personal_information/personal_information.json" to validPersonalInfoJson("safe_user").toByteArray()
            )
        )
        val malwareResult = scanner.extractAndScanZip(
            ByteArrayInputStream(malwareZip),
            tempDir, "u1", "j_malware", "mixed.zip"
        )
        assertTrue(malwareResult is SecurityScanOutcome.Safe)
        val safe = (malwareResult as SecurityScanOutcome.Safe).result
        assertEquals(1, safe.inspectedFiles.size)
        assertEquals(3, safe.rejectedErrors.size)
        assertTrue(safe.rejectedErrors.any { it.errorCode == "BLOCKED_EXECUTABLE_FILE" })
        assertTrue(safe.rejectedErrors.any { it.errorCode == "MALWARE_ELF_BINARY" })
        assertTrue(safe.rejectedErrors.any { it.errorCode == "MALICIOUS_SCRIPT_PAYLOAD" })

        tempDir.deleteRecursively()
    }

    // =========================================================================
    // FULL 18-CATEGORY SIMPLE MIGRATION, ALL 11 LIVE METRICS, OWNERSHIP & DEDUP
    // =========================================================================

    @Test
    fun full18CategoryMigration_usernameSync_live11Metrics_ownership_andDeduplication() {
        runBlocking {
            val tempDir = File(context.cacheDir, "ig_full_test_${System.nanoTime()}").apply { mkdirs() }
            val store = InMemoryInstagramMigrationStore()
            val engine = InstagramMigrationEngine(
                mediaCompressor = { file -> "data:image/jpeg;base64,TEST_${file.name}" }
            )

            val zipBytes = buildAuthenticFull18CategoryInstagramZip(username = "aryan_ig")

            // 1. Analyze against a DIFFERENT previous Instagram username -> MISMATCH_BLOCKED
            val mismatchPreview = engine.analyzeArchive(
                inputStream = ByteArrayInputStream(zipBytes),
                tempParentDir = tempDir,
                ownerId = "uid_1",
                archiveFileName = "instagram-aryan_ig-2026.zip",
                previousInstagramUsername = "someone_else",
                store = store
            ).getOrThrow()
            assertEquals(OwnershipVerificationStatus.MISMATCH_BLOCKED, mismatchPreview.ownership.status)
            val blockedExec = engine.executeMigration(
                preview = mismatchPreview,
                selectedCategories = setOf(InstagramCategoryType.POSTS),
                targetVisibility = "PRIVATE",
                authorProfile = sampleAuthor(),
                allowMismatchOverride = false,
                store = store
            )
            assertTrue(blockedExec.isFailure)

            // 2. Analyze against MATCHING handle -> VERIFIED_MATCH + all 18 categories
            val preview = engine.analyzeArchive(
                inputStream = ByteArrayInputStream(zipBytes),
                tempParentDir = tempDir,
                ownerId = "uid_1",
                archiveFileName = "instagram-aryan_ig-2026.zip",
                previousInstagramUsername = "aryan_ig",
                store = store
            ).getOrThrow()
            assertEquals(OwnershipVerificationStatus.VERIFIED_MATCH, preview.ownership.status)
            assertEquals(18, preview.categories.size)
            assertTrue(preview.archive.profile.bio.contains("🔥"))
            assertTrue(preview.archive.posts.first().caption.contains("🔥"))
            assertTrue(preview.archive.posts.first().hashtags.contains("vybes"))
            assertTrue(preview.archive.parseErrors.any { it.errorCode == "MISSING_MEDIA_FILE" })

            // 3. Execute full migration across all 18 categories
            val report1 = engine.executeMigration(
                preview = preview,
                selectedCategories = InstagramCategoryType.entries.toSet(),
                targetVisibility = "PRIVATE",
                authorProfile = sampleAuthor(),
                allowMismatchOverride = false,
                store = store
            ).getOrThrow()

            // Verify profile username, displayName, bio, website, avatar synced
            assertEquals("aryan_ig", store.lastUpdatedUsername)
            assertEquals("Aryan Creator", store.lastUpdatedDisplayName)
            assertTrue(store.lastUpdatedBio.orEmpty().contains("Making beats"))

            // Verify ALL 11 live dashboard counters populated accurately
            val live = engine.progress.value
            assertTrue(live.filesDetected >= 14)
            assertEquals(1, live.postsImported)
            assertEquals(1, live.reelsImported)
            assertEquals(1, live.photosImported)
            assertEquals(1, live.videosImported)
            assertEquals(2, live.followersProcessed)
            assertEquals(2, live.followingProcessed)
            assertEquals(2, live.conversationsImported)
            assertEquals(2, live.messagesImported)
            assertEquals(0, live.failedItems)
            assertTrue(live.unsupportedRecords >= 1)

            // Verify persisted summary mirrors photosImported & videosImported too
            assertEquals(1L, store.summary?.photosImported)
            assertEquals(1L, store.summary?.videosImported)
            assertEquals(2L, store.summary?.conversationsImported)
            assertEquals(2L, store.summary?.messagesImported)

            // Verify all other imported categories
            assertTrue((report1.importedSummary[InstagramCategoryType.HIGHLIGHTS] ?: 0) >= 1)
            assertTrue(report1.importedSummary[InstagramCategoryType.COMMENTS]!! >= 1)
            assertTrue(report1.importedSummary[InstagramCategoryType.LIKES]!! >= 1)
            assertTrue(report1.importedSummary[InstagramCategoryType.SAVED_CONTENT]!! >= 1)
            assertTrue(report1.importedSummary[InstagramCategoryType.MESSAGE_ATTACHMENTS]!! >= 1)

            // Verify strict privacy controls
            assertEquals(2, store.conversations.size)
            assertTrue(store.conversations.all { it.readOnlyArchive && it.ownerId == "uid_1" })
            assertTrue(store.posts.isNotEmpty())
            assertTrue(store.posts.all { it.second == "PRIVATE" })
            assertFalse(File(preview.archive.extractedRootPath).exists())

            // 4. Re-importing the exact same ZIP skips 100% of duplicates
            val prevPostCount = store.posts.size
            val prevConvCount = store.conversations.size
            val preview2 = engine.analyzeArchive(
                inputStream = ByteArrayInputStream(zipBytes),
                tempParentDir = tempDir,
                ownerId = "uid_1",
                archiveFileName = "instagram-aryan_ig-2026.zip",
                previousInstagramUsername = "aryan_ig",
                store = store
            ).getOrThrow()
            val report2 = engine.executeMigration(
                preview = preview2,
                selectedCategories = InstagramCategoryType.entries.toSet(),
                targetVisibility = "PRIVATE",
                authorProfile = sampleAuthor(),
                allowMismatchOverride = false,
                store = store
            ).getOrThrow()

            assertTrue(report2.skippedDuplicatesCount >= 10)
            assertEquals(prevPostCount, store.posts.size)
            assertEquals(prevConvCount, store.conversations.size)

            tempDir.deleteRecursively()
        }
    }

    @Test
    fun largeArchiveStress_pauseResume_cancelAndRetryFailed() {
        runBlocking {
            val tempDir = File(context.cacheDir, "ig_stress_${System.nanoTime()}").apply { mkdirs() }
            val store = InMemoryInstagramMigrationStore().apply {
                failNextPostImports = 1
            }
            val engine = InstagramMigrationEngine(
                mediaCompressor = { "data:image/jpeg;base64,STRESS" }
            )

            val followersJson = (1..120).joinToString(",", "[", "]") { idx ->
                """{"string_list_data":[{"href":"https://instagram.com/flw_$idx","value":"flw_$idx","timestamp":1710000$idx}]}"""
            }
            val followingJson = """{"relationships_following":[${
                (1..120).joinToString(",") { idx ->
                    """{"string_list_data":[{"href":"https://instagram.com/fng_$idx","value":"fng_$idx","timestamp":1710001$idx}]}"""
                }
            }]}"""
            val postsJson = (1..15).joinToString(",", "[", "]") { idx ->
                """{"media":[{"uri":"media/posts/p_$idx.jpg","creation_timestamp":17100020$idx,"title":"Large archive post #$idx #vybes"}]}"""
            }
            val entries = mutableMapOf<String, ByteArray>(
                "personal_information/personal_information/personal_information.json" to validPersonalInfoJson("stress_user").toByteArray(),
                "connections/followers_and_following/followers_1.json" to followersJson.toByteArray(),
                "connections/followers_and_following/following.json" to followingJson.toByteArray(),
                "your_instagram_activity/media/posts_1.json" to postsJson.toByteArray(),
                "your_instagram_activity/comments/post_comments_1.json" to "{BROKEN_JSON".toByteArray()
            )
            for (i in 1..15) {
                entries["media/posts/p_$i.jpg"] = minimalValidJpegBytes()
            }

            val preview = engine.analyzeArchive(
                inputStream = ByteArrayInputStream(buildZipBytes(entries)),
                tempParentDir = tempDir,
                ownerId = "uid_1",
                archiveFileName = "large_stress_export.zip",
                store = store
            ).getOrThrow()

            assertTrue(preview.archive.parseErrors.any { it.errorCode == "MALFORMED_JSON" })
            assertEquals(120, preview.archive.followers.size)
            assertEquals(120, preview.archive.following.size)

            val deferred = async {
                engine.executeMigration(
                    preview = preview,
                    selectedCategories = setOf(
                        InstagramCategoryType.POSTS,
                        InstagramCategoryType.PHOTOS,
                        InstagramCategoryType.FOLLOWERS,
                        InstagramCategoryType.FOLLOWING
                    ),
                    targetVisibility = "PRIVATE",
                    authorProfile = sampleAuthor(),
                    allowMismatchOverride = false,
                    store = store
                )
            }
            engine.pause()
            delay(50)
            engine.resume()
            val report = deferred.await().getOrThrow()

            assertEquals(1, report.failedCount)
            assertEquals("PARTIAL_SUCCESS", report.status)
            assertTrue(engine.progress.value.canRetryFailed)

            val recovered = engine.retryFailedItems()
            assertEquals(1, recovered)
            assertEquals(0, engine.progress.value.failedItems)
            assertFalse(engine.progress.value.canRetryFailed)

            val previewForCancel = engine.analyzeArchive(
                inputStream = ByteArrayInputStream(buildZipBytes(entries)),
                tempParentDir = tempDir,
                ownerId = "uid_1",
                archiveFileName = "cancel_test.zip",
                store = store
            ).getOrThrow()
            engine.cancel()
            assertEquals(MigrationPipelineStage.CANCELLED, engine.progress.value.stage)
            assertFalse(File(previewForCancel.archive.extractedRootPath).exists())

            tempDir.deleteRecursively()
        }
    }

    // =========================================================================
    // COMPOSE UI VERIFICATION FOR LIVE 11-METRIC DASHBOARD & PREVIEW
    // =========================================================================

    @Test
    fun simpleMigrationUi_rendersLive11MetricsDashboard_andConsentGatedPreview() {
        val parser = InstagramExportParser()
        val scanner = InstagramArchiveSecurityScanner()
        val tempDir = File(context.cacheDir, "ig_ui_test_${System.nanoTime()}").apply { mkdirs() }
        val extraction = (scanner.extractAndScanZip(
            ByteArrayInputStream(buildAuthenticFull18CategoryInstagramZip("ui_tester")),
            tempDir, "uid_1", "job_ui", "ui_export.zip"
        ) as SecurityScanOutcome.Safe).result
        val parsed = parser.parseExtractedArchive(extraction, "uid_1")
        val preview = parser.buildPreview(parsed)

        var consent = false

        composeRule.setContent {
            VybesTheme(darkTheme = true) {
                androidx.compose.foundation.layout.Column {
                    InstagramMigrationDashboardCard(
                        migration = InstagramMigration(
                            ownerId = "uid_1",
                            exportInstagramUsername = "ui_tester",
                            status = "COMPLETED"
                        ),
                        liveProgress = MigrationLiveProgress(
                            stage = MigrationPipelineStage.RUNNING,
                            filesDetected = 42,
                            postsImported = 5,
                            reelsImported = 2,
                            photosImported = 8,
                            videosImported = 3,
                            followersProcessed = 120,
                            followingProcessed = 90,
                            conversationsImported = 4,
                            messagesImported = 65,
                            failedItems = 1,
                            unsupportedRecords = 3
                        )
                    )
                    InstagramArchivePreviewSection(
                        preview = preview,
                        selectedCategories = setOf(InstagramCategoryType.POSTS, InstagramCategoryType.DIRECT_MESSAGES),
                        targetVisibility = "PRIVATE",
                        consentAccepted = consent,
                        mismatchOverrideAccepted = false,
                        onToggleCategory = {},
                        onSelectAll = {},
                        onSelectVisibility = {},
                        onToggleConsent = { consent = it },
                        onToggleMismatchOverride = {},
                        onRequestConfirmStart = {},
                        onDiscardPreview = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag("instagram_migration_dashboard").assertIsDisplayed()
        composeRule.onNodeWithText("Live Migration Dashboard").assertIsDisplayed()
        composeRule.onNodeWithTag("metric_files_detected").assertIsDisplayed()
        composeRule.onNodeWithTag("metric_posts_imported").assertIsDisplayed()
        composeRule.onNodeWithTag("metric_reels_imported").assertIsDisplayed()
        composeRule.onNodeWithTag("metric_photos_imported").assertIsDisplayed()
        composeRule.onNodeWithTag("metric_videos_imported").assertIsDisplayed()
        composeRule.onNodeWithTag("metric_followers_processed").assertIsDisplayed()
        composeRule.onNodeWithTag("metric_following_processed").assertIsDisplayed()
        composeRule.onNodeWithTag("metric_conversations_imported").assertIsDisplayed()
        composeRule.onNodeWithTag("metric_messages_imported").assertIsDisplayed()
        composeRule.onNodeWithTag("metric_failed_records").assertIsDisplayed()
        composeRule.onNodeWithTag("metric_unsupported_records").assertIsDisplayed()

        // Confirm & Import button MUST stay disabled until user accepts ownership checkbox
        composeRule.onNodeWithTag("confirm_start_migration_button").assertIsNotEnabled()

        tempDir.deleteRecursively()
    }

    // =========================================================================
    // TEST FIXTURES & IN-MEMORY STORE
    // =========================================================================

    private fun sampleAuthor() = UserProfile(
        userId = "uid_1",
        username = "aryan",
        displayName = "Aryan"
    )

    private fun validPersonalInfoJson(username: String): String = """
        {
          "profile_user": [
            {
              "string_map_data": {
                "Username": { "value": "$username" },
                "Name": { "value": "Aryan Creator" },
                "Bio": { "value": "Making beats \u00f0\u009f\u0094\u00a5" },
                "Website": { "value": "https://vybes.app" },
                "Email": { "value": "aryan@example.com" }
              }
            }
          ]
        }
    """.trimIndent()

    private fun minimalValidJpegBytes(): ByteArray = byteArrayOf(
        0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(),
        0x00, 0x10, 0x4A, 0x46, 0x49, 0x46, 0x00, 0x01,
        0xFF.toByte(), 0xD9.toByte()
    )

    private fun minimalValidMp4Bytes(): ByteArray = byteArrayOf(
        0x00, 0x00, 0x00, 0x18, 0x66, 0x74, 0x79, 0x70, 0x69, 0x73, 0x6F, 0x6D
    )

    private fun buildAuthenticFull18CategoryInstagramZip(username: String): ByteArray {
        val entries = linkedMapOf<String, ByteArray>(
            "personal_information/personal_information/personal_information.json" to validPersonalInfoJson(username).toByteArray(),
            "your_instagram_activity/media/profile_photos.json" to """
                {"ig_profile_picture":[{"uri":"media/profile/avatar.jpg","creation_timestamp":1715000000}]}
            """.trimIndent().toByteArray(),
            "media/profile/avatar.jpg" to minimalValidJpegBytes(),
            "your_instagram_activity/media/posts_1.json" to """
                [
                  {
                    "media": [
                      {
                        "uri": "media/posts/sunset.jpg",
                        "creation_timestamp": 1715100000,
                        "title": "Sunset vibes \u00f0\u009f\u0094\u00a5 #vybes #music",
                        "media_metadata": {
                          "photo_metadata": {
                            "exif_data": [{"latitude": 19.0760, "longitude": 72.8777, "camera_position": "back"}]
                          }
                        }
                      }
                    ]
                  }
                ]
            """.trimIndent().toByteArray(),
            "media/posts/sunset.jpg" to minimalValidJpegBytes(),
            "your_instagram_activity/media/reels.json" to """
                {"ig_reels_media":[{"media":[{"uri":"media/reels/beat_clip.mp4","creation_timestamp":1715200000,"title":"New reel #studio"}]}]}
            """.trimIndent().toByteArray(),
            "media/reels/beat_clip.mp4" to minimalValidMp4Bytes(),
            "your_instagram_activity/media/stories.json" to """
                {"ig_stories":[
                  {"uri":"media/stories/live_story.jpg","creation_timestamp":1715300000,"title":"Backstage"},
                  {"uri":"media/stories/expired_missing.jpg","creation_timestamp":1715300001,"title":"Expired"}
                ]}
            """.trimIndent().toByteArray(),
            "media/stories/live_story.jpg" to minimalValidJpegBytes(),
            "your_instagram_activity/media/archived_posts.json" to """
                {"ig_archived_post_media":[{"media":[{"uri":"media/posts/highlight_1.jpg","creation_timestamp":1715400000,"title":"Tour 2026"}]}]}
            """.trimIndent().toByteArray(),
            "media/posts/highlight_1.jpg" to minimalValidJpegBytes(),
            "connections/followers_and_following/followers_1.json" to """
                [
                  {"string_list_data":[{"href":"https://instagram.com/maya_dj","value":"maya_dj","timestamp":1715500000}]},
                  {"string_list_data":[{"href":"https://instagram.com/kai_beats","value":"kai_beats","timestamp":1715500100}]}
                ]
            """.trimIndent().toByteArray(),
            "connections/followers_and_following/following.json" to """
                {
                  "relationships_following": [
                    {"string_list_data":[{"href":"https://instagram.com/maya_dj","value":"maya_dj","timestamp":1715500200}]},
                    {"string_list_data":[{"href":"https://instagram.com/nova_synth","value":"nova_synth","timestamp":1715500300}]}
                  ]
                }
            """.trimIndent().toByteArray(),
            "your_instagram_activity/comments/post_comments_1.json" to """
                [{"string_map_data":{"Comment":{"value":"Fire track!"},"Media Owner":{"value":"maya_dj"},"Time":{"timestamp":1715600000}}}]
            """.trimIndent().toByteArray(),
            "your_instagram_activity/likes/liked_posts.json" to """
                {"likes_media_likes":[{"title":"maya_dj","string_list_data":[{"href":"https://instagram.com/p/123","timestamp":1715700000}]}]}
            """.trimIndent().toByteArray(),
            "your_instagram_activity/saved/saved_posts.json" to """
                {"saved_saved_media":[{"title":"kai_beats","string_map_data":{"Saved on":{"href":"https://instagram.com/p/456","timestamp":1715800000}}}]}
            """.trimIndent().toByteArray(),
            "your_instagram_activity/messages/inbox/maya_123/message_1.json" to """
                {
                  "participants": [{"name": "Aryan"}, {"name": "Maya"}],
                  "title": "Maya",
                  "messages": [
                    {
                      "sender_name": "Maya",
                      "timestamp_ms": 1715900000000,
                      "content": "Check this photo!",
                      "photos": [{"uri": "your_instagram_activity/messages/inbox/maya_123/photos/chat_pic.jpg"}],
                      "reactions": [{"reaction": "\u00e2\u009d\u00a4\u00ef\u00b8\u008f", "actor": "Aryan"}]
                    }
                  ]
                }
            """.trimIndent().toByteArray(),
            "your_instagram_activity/messages/inbox/maya_123/photos/chat_pic.jpg" to minimalValidJpegBytes(),
            "your_instagram_activity/messages/inbox/studio_crew_99/message_1.json" to """
                {
                  "participants": [{"name": "Aryan"}, {"name": "Maya"}, {"name": "Kai"}],
                  "title": "Studio Crew",
                  "messages": [
                    {"sender_name": "Kai", "timestamp_ms": 1715910000000, "content": "Dropping tonight!"}
                  ]
                }
            """.trimIndent().toByteArray()
        )
        return buildZipBytes(entries)
    }

    private fun buildZipBytes(entries: Map<String, ByteArray>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            for ((name, data) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(data)
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    private class InMemoryInstagramMigrationStore : InstagramMigrationStore {
        val records = mutableListOf<MigrationRecord>()
        val conversations = mutableListOf<ImportedConversation>()
        val media = mutableListOf<ImportedMedia>()
        val posts = mutableListOf<Pair<String, String>>()
        val stories = mutableListOf<String>()
        val highlights = mutableListOf<String>()
        val errors = mutableListOf<MigrationError>()
        val jobs = mutableListOf<MigrationJob>()
        val auditLogs = mutableListOf<MigrationAuditLog>()
        var summary: InstagramMigration? = null
        var failNextPostImports: Int = 0
        var lastUpdatedUsername: String? = null
        var lastUpdatedDisplayName: String? = null
        var lastUpdatedBio: String? = null

        override suspend fun loadExistingDuplicateIds(ownerId: String): Set<String> =
            (records.map { it.duplicateId } + conversations.map { it.duplicateId }).toSet()

        override suspend fun saveMigrationSummary(ownerId: String, summary: InstagramMigration) {
            this.summary = summary
        }

        override suspend fun saveJob(ownerId: String, job: MigrationJob) {
            jobs.add(job)
        }

        override suspend fun saveFiles(ownerId: String, files: List<MigrationFile>) = Unit
        override suspend fun saveCategories(ownerId: String, categories: List<MigrationCategory>) = Unit

        override suspend fun saveRecord(ownerId: String, record: MigrationRecord) {
            records.add(record)
        }

        override suspend fun saveError(ownerId: String, error: MigrationError) {
            errors.add(error)
        }

        override suspend fun saveImportedMedia(ownerId: String, media: ImportedMedia) {
            this.media.add(media)
        }

        override suspend fun saveImportedConversation(ownerId: String, conversation: ImportedConversation) {
            conversations.add(conversation)
        }

        override suspend fun saveAuditLog(ownerId: String, log: MigrationAuditLog) {
            auditLogs.add(log)
        }

        override suspend fun importPostToVybes(
            author: UserProfile,
            mediaType: String,
            mediaUrl: String,
            mediaUrls: List<String>,
            caption: String,
            hashtags: List<String>,
            location: String,
            visibility: String,
            originalContentId: String,
            migrationJobId: String,
            duplicateId: String,
            originalCreatedAtEpochMs: Long
        ): String {
            if (failNextPostImports > 0) {
                failNextPostImports--
                throw IllegalStateException("Simulated transient Firestore write error")
            }
            val id = "ig_post_${duplicateId.take(12)}"
            posts.add(id to visibility)
            return id
        }

        override suspend fun importStoryToVybes(
            author: UserProfile,
            mediaUrl: String,
            mediaType: String,
            overlayText: String,
            originalContentId: String,
            migrationJobId: String,
            duplicateId: String,
            originalCreatedAtEpochMs: Long
        ): String {
            val id = "ig_story_${duplicateId.take(12)}"
            stories.add(id)
            return id
        }

        override suspend fun importHighlightToVybes(
            author: UserProfile,
            title: String,
            coverUrl: String,
            caption: String,
            mediaUrls: List<String>,
            originalContentId: String,
            migrationJobId: String,
            duplicateId: String,
            originalCreatedAtEpochMs: Long
        ): String {
            val id = "ig_hl_${duplicateId.take(12)}"
            highlights.add(id)
            return id
        }

        override suspend fun updateProfileFromInstagram(
            uid: String,
            username: String?,
            displayName: String?,
            bio: String?,
            website: String?,
            avatarUrl: String?
        ) {
            if (username != null) lastUpdatedUsername = username
            if (displayName != null) lastUpdatedDisplayName = displayName
            if (bio != null) lastUpdatedBio = bio
        }
    }
}
