package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddBusiness
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.MediaUtils
import com.example.data.model.CatalogueUpdate
import com.example.data.model.DistributionPartner
import com.example.data.model.GlobalCatalogueSummary
import com.example.data.model.IngestionJob
import com.example.data.model.MusicRights
import com.example.data.model.ReleaseDelivery
import com.example.data.model.TakedownRequest
import com.example.music.provider.ProviderAvailability
import com.example.music.provider.ProviderDescriptor
import com.example.music.ui.ProviderStatusSheetContent
import com.example.ui.theme.AmberGlow
import com.example.ui.theme.CharcoalBorder
import com.example.ui.theme.CharcoalCard
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.ElectricGreen
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.RosePulse

/**
 * Admin Dashboard — Global Music Catalogue & Automatic New Release Distribution Control Center.
 * Displays all 15 global KPIs, manages distribution partners (DDEX ERN / SFTP / API / Aggregator),
 * triggers 15-step automatic ingestion & monitoring sweeps, audits licensing/rights & deduplication,
 * and enforces the non-overridable legal rights requirement.
 */
@Composable
fun AdminGlobalCatalogueSection(
    summary: GlobalCatalogueSummary,
    partners: List<DistributionPartner>,
    deliveries: List<ReleaseDelivery>,
    jobs: List<IngestionJob>,
    rightsList: List<MusicRights>,
    updates: List<CatalogueUpdate>,
    takedowns: List<TakedownRequest>,
    onRegisterPartner: (
        name: String,
        ddexPartyId: String,
        partnerType: String,
        deliveryMethod: String,
        endpointOrHost: String,
        territories: List<String>,
        secret: String,
        onDone: () -> Unit
    ) -> Unit,
    onTogglePartnerActive: (String, Boolean) -> Unit,
    onIngestDdexRelease: (DistributionPartner, String, String, () -> Unit) -> Unit,
    onRunMonitorSweep: () -> Unit,
    onExecuteTakedown: (TakedownRequest) -> Unit,
    providerHealthReports: List<ProviderDescriptor> = emptyList(),
    isCheckingProviders: Boolean = false,
    onCheckProviders: () -> Unit = {}
) {
    var showAddPartnerDialog by remember { mutableStateOf(false) }
    var showDdexIngestDialog by remember { mutableStateOf(false) }
    var showProviderStatusPage by remember { mutableStateOf(false) }

    if (showProviderStatusPage) {
        AlertDialog(
            onDismissRequest = { showProviderStatusPage = false },
            text = {
                ProviderStatusSheetContent(
                    descriptors = providerHealthReports,
                    isRefreshing = isCheckingProviders,
                    onRefresh = onCheckProviders
                )
            },
            confirmButton = {
                TextButton(onClick = { showProviderStatusPage = false }) { Text("Close") }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("admin_global_catalogue_section"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Mandatory Legal Policy Banner
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = NeonPurple.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, ElectricGreen.copy(alpha = 0.65f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Rounded.Shield, contentDescription = null, tint = ElectricGreen)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Mandatory Global Rights Enforcement",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Tracks without verified legal licensing, valid territory rights, and streaming permission are strictly blocked from playback — even administrators cannot override missing legal rights.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Music Provider Availability & Configuration Status Summary
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = CharcoalCard,
            border = BorderStroke(1.dp, CharcoalBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Music Sources (${providerHealthReports.count { it.availability == ProviderAvailability.CONFIGURED }} configured)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = onCheckProviders, enabled = !isCheckingProviders) { Text("Refresh") }
                        TextButton(onClick = { showProviderStatusPage = true }) { Text("Details") }
                    }
                }
                providerHealthReports.forEach { d ->
                    Text(
                        text = "• ${d.displayName}: ${d.availability.name.replace('_', ' ')}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Complete Global Catalogue KPI Grid (15 metrics in 5 clean 3-column rows)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlobalKpiTile("Total Songs", "${summary.totalSongs}", ElectricGreen, Modifier.weight(1f))
                GlobalKpiTile("Albums", "${summary.totalAlbums}", NeonPurple, Modifier.weight(1f))
                GlobalKpiTile("Artists", "${summary.totalArtists}", CyberCyan, Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlobalKpiTile("Labels", "${summary.totalLabels}", NeonPurple, Modifier.weight(1f))
                GlobalKpiTile("Partners", "${summary.totalDistributors}", ElectricGreen, Modifier.weight(1f))
                GlobalKpiTile("New Today", "${summary.newReleasesToday}", ElectricGreen, Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlobalKpiTile("This Week", "${summary.newReleasesThisWeek}", CyberCyan, Modifier.weight(1f))
                GlobalKpiTile("Pending", "${summary.pendingReleases}", AmberGlow, Modifier.weight(1f))
                GlobalKpiTile("Scheduled", "${summary.scheduledReleases}", AmberGlow, Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlobalKpiTile("Failed Dlv.", "${summary.failedDeliveries}", RosePulse, Modifier.weight(1f))
                GlobalKpiTile("Duplicates", "${summary.duplicateReleases}", NeonPurple, Modifier.weight(1f))
                GlobalKpiTile("Rights OK", "${summary.rightsVerifiedCount}", ElectricGreen, Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlobalKpiTile("Unverified", "${summary.rightsUnverifiedCount}", RosePulse, Modifier.weight(1f))
                GlobalKpiTile("Expiring", "${summary.expiringLicencesCount}", AmberGlow, Modifier.weight(1f))
                GlobalKpiTile("Takedowns", "${summary.openTakedownRequests}", RosePulse, Modifier.weight(1f))
            }
        }

        // Operations Action Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = { showAddPartnerDialog = true },
                colors = ButtonDefaults.buttonColors(containerColor = ElectricGreen, contentColor = ObsidianBlack),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("admin_add_partner_btn")
            ) {
                Icon(Icons.Rounded.AddBusiness, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Partner", fontWeight = FontWeight.Bold, maxLines = 1)
            }
            Button(
                onClick = { showDdexIngestDialog = true },
                enabled = partners.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = NeonPurple, contentColor = Color.White),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("admin_ingest_ddex_btn")
            ) {
                Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("DDEX ERN", fontWeight = FontWeight.Bold, maxLines = 1)
            }
            OutlinedButton(
                onClick = onRunMonitorSweep,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("admin_run_monitor_btn")
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Monitor", maxLines = 1)
            }
        }

        // 1. Distribution Partners
        Text("Distribution Partners (${partners.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (partners.isEmpty()) {
            EmptyInfoBox("No external labels, distributors, or aggregators onboarded yet. Tap Partner to register an authorized DDEX ERN / SFTP / API feed.")
        } else {
            partners.forEach { partner ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = CharcoalCard,
                    border = BorderStroke(1.dp, CharcoalBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(partner.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(
                                "${partner.partnerType} • ${partner.deliveryMethod} • ${partner.ddexPartyId}",
                                style = MaterialTheme.typography.labelSmall,
                                color = CyberCyan
                            )
                            Text(
                                "Territories: ${partner.authorizedTerritories.joinToString()}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = partner.active,
                            onCheckedChange = { onTogglePartnerActive(partner.id, it) }
                        )
                    }
                }
            }
        }

        // 2. Automated 15-Step Ingestion Jobs & Delivery Health
        Text("Ingestion Jobs & Deliveries (${jobs.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (jobs.isEmpty()) {
            EmptyInfoBox("Incoming DDEX ERN release deliveries and 15-step ingestion pipeline logs appear here in real time.")
        } else {
            jobs.take(8).forEach { job ->
                val statusColor = when (job.status) {
                    "PUBLISHED" -> ElectricGreen
                    "SCHEDULED", "DUPLICATE_MERGED" -> AmberGlow
                    else -> RosePulse
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = CharcoalCard,
                    border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                job.releaseTitle.ifBlank { job.deliveryId },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(job.status, style = MaterialTheme.typography.labelSmall, color = statusColor, fontWeight = FontWeight.Bold)
                        }
                        Text(
                            "${job.partnerName} • Step ${job.currentStep}/${job.totalSteps} • Retries: ${job.retryCount}/${job.maxRetries}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (job.errorMessage.isNotBlank()) {
                            Text("${job.errorCode}: ${job.errorMessage}", style = MaterialTheme.typography.labelSmall, color = RosePulse)
                        }
                    }
                }
            }
        }

        // 3. Rights & Licensing Ledger
        Text("Verified Rights & Licensing (${rightsList.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (rightsList.isEmpty()) {
            EmptyInfoBox("MusicRights records (recording/composition/publishing rights, territories, expiry dates) are created automatically during verified DDEX ingestion.")
        } else {
            rightsList.take(6).forEach { r ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = CharcoalCard,
                    border = BorderStroke(1.dp, CharcoalBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Rounded.VerifiedUser,
                            contentDescription = null,
                            tint = if (r.verified && r.takedownStatus == "NONE") ElectricGreen else RosePulse
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "${r.recordingRightsHolder} • ${r.isrc.ifBlank { r.trackId }}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "Agreement: ${r.licensingAgreementId} • Territories: ${r.authorizedTerritories.joinToString()}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // 4. Deduplication & Catalogue Updates
        if (updates.isNotEmpty()) {
            Text("Catalogue Updates & Deduplication (${updates.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            updates.take(5).forEach { upd ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = CharcoalCard,
                    border = BorderStroke(1.dp, CharcoalBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(upd.updateType.replace('_', ' '), style = MaterialTheme.typography.labelMedium, color = CyberCyan, fontWeight = FontWeight.Bold)
                        Text(upd.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        // 5. Global Takedown Requests
        if (takedowns.isNotEmpty()) {
            Text("Takedown Requests (${takedowns.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            takedowns.forEach { td ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = CharcoalCard,
                    border = BorderStroke(1.dp, RosePulse.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "${td.requesterName.ifBlank { "Rights Holder" }} • ${td.isrc.ifBlank { td.trackId }}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(td.reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Status: ${td.status}", style = MaterialTheme.typography.labelSmall, color = if (td.status == "OPEN") RosePulse else ElectricGreen)
                        }
                        if (td.status == "OPEN") {
                            Button(
                                onClick = { onExecuteTakedown(td) },
                                colors = ButtonDefaults.buttonColors(containerColor = RosePulse, contentColor = Color.White),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Rounded.Gavel, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Execute")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddPartnerDialog) {
        AddDistributionPartnerDialog(
            onDismiss = { showAddPartnerDialog = false },
            onSubmit = { name, ddexId, type, method, endpoint, territories, secret ->
                onRegisterPartner(name, ddexId, type, method, endpoint, territories, secret) {
                    showAddPartnerDialog = false
                }
            }
        )
    }

    if (showDdexIngestDialog && partners.isNotEmpty()) {
        IngestDdexReleaseDialog(
            partners = partners,
            onDismiss = { showDdexIngestDialog = false },
            onIngest = { partner, secret, xml ->
                onIngestDdexRelease(partner, secret, xml) { showDdexIngestDialog = false }
            }
        )
    }
}

@Composable
private fun GlobalKpiTile(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = CharcoalCard,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = accent)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun EmptyInfoBox(text: String) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = CharcoalCard,
        border = BorderStroke(1.dp, CharcoalBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Public, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(18.dp))
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun AddDistributionPartnerDialog(
    onDismiss: () -> Unit,
    onSubmit: (String, String, String, String, String, List<String>, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var ddexPartyId by remember { mutableStateOf("PADPIDA2026VYBES01") }
    var partnerType by remember { mutableStateOf("RECORD_LABEL") }
    var deliveryMethod by remember { mutableStateOf("DDEX_ERN_API") }
    var endpoint by remember { mutableStateOf("https://feeds.partner.example/ddex/ern") }
    var territoriesText by remember { mutableStateOf("GLOBAL") }
    var secret by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CharcoalCard,
        title = { Text("Onboard Distribution Partner") },
        text = {
            Column(
                modifier = Modifier
                    .height(380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Partner / Label Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = ddexPartyId, onValueChange = { ddexPartyId = it }, label = { Text("DDEX Party ID (DPID)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("Partner Type", style = MaterialTheme.typography.labelMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("RECORD_LABEL", "DISTRIBUTOR", "AGGREGATOR", "LICENSED_PROVIDER", "INDEPENDENT_ARTIST").forEach { t ->
                        FilterChip(selected = partnerType == t, onClick = { partnerType = t }, label = { Text(t.replace('_', ' ')) })
                    }
                }
                Text("Delivery Method", style = MaterialTheme.typography.labelMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("DDEX_ERN_API", "SFTP_FEED", "AGGREGATOR_WEBHOOK", "DIRECT_STUDIO").forEach { m ->
                        FilterChip(selected = deliveryMethod == m, onClick = { deliveryMethod = m }, label = { Text(m.replace('_', ' ')) })
                    }
                }
                OutlinedTextField(value = endpoint, onValueChange = { endpoint = it }, label = { Text("API Endpoint / SFTP Host") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = territoriesText, onValueChange = { territoriesText = it }, label = { Text("Authorized Territories (comma ISO codes)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = secret, onValueChange = { secret = it }, label = { Text("Webhook HMAC Secret / SFTP Fingerprint *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val territories = territoriesText.split(",").map { it.trim().uppercase() }.filter { it.isNotBlank() }
                    onSubmit(name, ddexPartyId, partnerType, deliveryMethod, endpoint, territories, secret)
                },
                enabled = name.trim().length >= 2 && secret.trim().length >= 4,
                colors = ButtonDefaults.buttonColors(containerColor = ElectricGreen, contentColor = ObsidianBlack)
            ) { Text("Onboard", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun IngestDdexReleaseDialog(
    partners: List<DistributionPartner>,
    onDismiss: () -> Unit,
    onIngest: (DistributionPartner, String, String) -> Unit
) {
    var selectedPartner by remember { mutableStateOf(partners.first()) }
    var secret by remember { mutableStateOf("") }
    var xmlPayload by remember {
        mutableStateOf(
            """
            <NewReleaseMessage>
              <MessageId>MSG-2026-001</MessageId>
              <PartyId>${selectedPartner.ddexPartyId}</PartyId>
              <PartyName>${selectedPartner.name}</PartyName>
              <ReleaseType>SINGLE</ReleaseType>
              <ICPN>198765432101</ICPN>
              <ReleaseTitle>Seoul Midnight Pulse</ReleaseTitle>
              <DisplayArtistName>Hana Park</DisplayArtistName>
              <LabelName>${selectedPartner.name}</LabelName>
              <PLineText>${selectedPartner.name} Licensed</PLineText>
              <GenreText>K-Pop</GenreText>
              <LanguageOfPerformance>Korean</LanguageOfPerformance>
              <OriginCountry>South Korea</OriginCountry>
              <ReleaseArtworkUrl>${MediaUtils.PRESET_ELECTRONIC}</ReleaseArtworkUrl>
              <ReleaseDate>2026-12-06</ReleaseDate>
              <ReleaseTimezone>Asia/Seoul</ReleaseTimezone>
              <DealList>
                <LicensingAgreementId>LIC-KR-2026-01</LicensingAgreementId>
                <RecordingRightsHolder>${selectedPartner.name}</RecordingRightsHolder>
                <TerritoryCode>GLOBAL</TerritoryCode>
                <StreamingAllowed>true</StreamingAllowed>
              </DealList>
              <SoundRecording>
                <ISRC>KRVYB2600101</ISRC>
                <TitleText>Seoul Midnight Pulse</TitleText>
                <Duration>PT3M18S</Duration>
                <AudioUrl>vybes://original/vybes_orig_01</AudioUrl>
              </SoundRecording>
            </NewReleaseMessage>
            """.trimIndent()
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CharcoalCard,
        title = { Text("Ingest DDEX ERN Release") },
        text = {
            Column(
                modifier = Modifier
                    .height(390.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Select Authorized Partner", style = MaterialTheme.typography.labelMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    partners.forEach { p ->
                        FilterChip(selected = selectedPartner.id == p.id, onClick = { selectedPartner = p }, label = { Text(p.name) })
                    }
                }
                OutlinedTextField(
                    value = secret,
                    onValueChange = { secret = it },
                    label = { Text("Partner Signing Secret *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = xmlPayload,
                    onValueChange = { xmlPayload = it },
                    label = { Text("DDEX ERN XML Payload") },
                    minLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onIngest(selectedPartner, secret, xmlPayload) },
                enabled = secret.trim().length >= 4 && xmlPayload.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = ElectricGreen, contentColor = ObsidianBlack)
            ) { Text("Run 15-Step Ingestion", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
