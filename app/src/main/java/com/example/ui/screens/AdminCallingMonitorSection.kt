package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.calling.AdminCallMetricsSnapshot
import com.example.calling.CallAbuseReport
import com.example.ui.components.formatRelativeTime
import com.example.ui.theme.AmberGlow
import com.example.ui.theme.ElectricGreen
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.RosePulse

/**
 * Authorized Admin Calling System Monitoring section embedded inside AdminDashboardScreen.
 */
@Composable
fun AdminCallingMonitorSection(
    metrics: AdminCallMetricsSnapshot,
    abuseReports: List<CallAbuseReport>,
    onResolveAbuseReport: (reportId: String, status: String) -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("admin_calling_monitor_section"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Real-Time Calling Operations", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                "Live WebRTC / LiveKit SFU cluster health, TURN pool telemetry, regional traffic, and safety moderation.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Top KPI Row 1: Active Calls Breakdown
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AdminCallMetricTile("Active Calls", "${metrics.activeCallsCount}", ElectricGreen, Modifier.weight(1f))
                AdminCallMetricTile("Voice Calls", "${metrics.activeVoiceCallsCount}", Color(0xFF4FC3F7), Modifier.weight(1f))
                AdminCallMetricTile("Video Calls", "${metrics.activeVideoCallsCount}", NeonPurple, Modifier.weight(1f))
                AdminCallMetricTile("Group Calls", "${metrics.activeGroupCallsCount}", AmberGlow, Modifier.weight(1f))
            }
        }

        // Top KPI Row 2: Online Users, Failed Calls, Setup Latency, Open Abuse
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AdminCallMetricTile("Online Users", "${metrics.onlineUsersCount}", ElectricGreen, Modifier.weight(1f))
                AdminCallMetricTile("Avg Setup", "${metrics.avgConnectionTimeMs}ms", Color(0xFF4FC3F7), Modifier.weight(1f))
                AdminCallMetricTile("Failed Calls", "${metrics.failedCallsCount}", if (metrics.failedCallsCount > 0) RosePulse else ElectricGreen, Modifier.weight(1f))
                AdminCallMetricTile("Abuse Open", "${metrics.openAbuseReportsCount}", if (metrics.openAbuseReportsCount > 0) AmberGlow else ElectricGreen, Modifier.weight(1f))
            }
        }

        // Media Server (SFU) & TURN Pool Health + Capacity Utilization
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Router, contentDescription = null, tint = ElectricGreen)
                        Text("Media Server (SFU) & TURN Health", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    HealthBadgeRow("Media / SFU Plane", metrics.mediaServerHealth)
                    HealthBadgeRow("TURN Relay Pool", metrics.turnPoolHealth)
                    HealthBadgeRow("TURN Fallback Rate", "${metrics.turnFallbackRatePct}% of sessions")

                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Cluster Capacity Utilization (100K call target)", style = MaterialTheme.typography.labelMedium)
                        Text("${metrics.capacityUtilizationPct}%", style = MaterialTheme.typography.labelLarge, color = ElectricGreen, fontWeight = FontWeight.Bold)
                    }
                    LinearProgressIndicator(
                        progress = { (metrics.capacityUtilizationPct / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(8.dp),
                        color = if (metrics.capacityUtilizationPct > 80) RosePulse else ElectricGreen
                    )
                }
            }
        }

        // Network Quality Statistics
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Speed, contentDescription = null, tint = NeonPurple)
                        Text("Global Network Quality Stats", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Avg RTT: ${metrics.avgRttMs} ms", style = MaterialTheme.typography.bodySmall)
                        Text("Avg Jitter: ${metrics.avgJitterMs} ms", style = MaterialTheme.typography.bodySmall)
                        Text("Avg Loss: ${"%.2f".format(metrics.avgPacketLossPct)}%", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        // Regional Traffic Distribution
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Public, contentDescription = null, tint = ElectricGreen)
                        Text("Regional Traffic Distribution", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    metrics.regionalTraffic.forEach { reg ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(reg.region, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${reg.activeRooms} active • ${reg.totalEvents} events • RTT ${reg.avgRttMs}ms • TURN ${reg.turnFallbackPct}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            val badgeColor = when (reg.healthStatus) {
                                "HEALTHY" -> ElectricGreen
                                "HIGH_LATENCY" -> AmberGlow
                                else -> RosePulse
                            }
                            Text(reg.healthStatus, style = MaterialTheme.typography.labelSmall, color = badgeColor, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Recent Call Errors & Failures Log
        item {
            Text("Recent Call Error Logs (${metrics.recentErrors.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        if (metrics.recentErrors.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = ElectricGreen)
                        Text("No failed calls or WebRTC errors recorded.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        } else {
            items(metrics.recentErrors, key = { it.id.ifBlank { "${it.roomId}_${it.createdAt}" } }) { err ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = RosePulse.copy(alpha = 0.1f),
                    border = BorderStroke(1.dp, RosePulse.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = RosePulse, modifier = Modifier.size(16.dp))
                            Text(
                                "${err.errorCode.ifBlank { err.eventType }} • ${err.region}",
                                style = MaterialTheme.typography.labelLarge,
                                color = RosePulse,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (err.errorDetail.isNotBlank()) {
                            Text(err.errorDetail, style = MaterialTheme.typography.bodySmall)
                        }
                        Text(
                            "Room ${err.roomId} • ${err.callType} (${err.mode}) • ${formatRelativeTime(err.createdAt)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Call Abuse Reports Queue
        if (abuseReports.isNotEmpty()) {
            item {
                Spacer(Modifier.height(4.dp))
                Text("Call Abuse & Spam Reports (${abuseReports.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            items(abuseReports, key = { it.id }) { report ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, AmberGlow.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = AmberGlow, modifier = Modifier.size(16.dp))
                                Text("@${report.reportedUsername} (${report.category})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            }
                            Text(report.status, style = MaterialTheme.typography.labelSmall, color = ElectricGreen)
                        }
                        Text("Reported by @${report.reporterUsername}: ${report.details}", style = MaterialTheme.typography.bodySmall)
                        if (report.status == "OPEN") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { onResolveAbuseReport(report.id, "ACTION_TAKEN") },
                                    colors = ButtonDefaults.buttonColors(containerColor = ElectricGreen, contentColor = ObsidianBlack)
                                ) { Text("Action Taken") }
                                OutlinedButton(onClick = { onResolveAbuseReport(report.id, "DISMISSED") }) {
                                    Text("Dismiss")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminCallMetricTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = accent, maxLines = 1)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun HealthBadgeRow(label: String, status: String) {
    val color = when {
        status.contains("OPERATIONAL") || status.contains("ACTIVE") -> ElectricGreen
        status.contains("UNCONFIGURED") || status.contains("HIGH") -> AmberGlow
        status.contains("DEGRADED") -> RosePulse
        else -> MaterialTheme.colorScheme.onSurface
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(status, style = MaterialTheme.typography.labelMedium, color = color, fontWeight = FontWeight.Bold)
    }
}
