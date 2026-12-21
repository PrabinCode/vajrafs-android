/*
 * Copyright (C) 2026 Prabin Chandra Shrestha (PrabinCode)
 * Project: VajraFS
 * GitHub: https://github.com/PrabinCode/vajrafs-android
 *
 * Licensed under the GNU General Public License v3.0 (GPL-3.0)
 */
package com.prabincode.vajrafs.ui.screens.settings

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.prabincode.vajrafs.data.shizuku.ShizukuBridge
import com.prabincode.vajrafs.data.shizuku.ShizukuStatus

/**
 * GitHub (sideload) build only: Shizuku access card for browsing/editing Android/data & Android/obb.
 */
@Composable
fun AdvancedSection() {
    val context = LocalContext.current
    val status by ShizukuBridge.status.collectAsState()
    var shizukuEnabled by remember { mutableStateOf(ShizukuBridge.isEnabled(context)) }

    LaunchedEffect(Unit) {
        ShizukuBridge.init(context)
    }

    val statusText = when (status) {
        ShizukuStatus.NOT_INSTALLED -> "Shizuku app not installed"
        ShizukuStatus.NOT_RUNNING -> "Shizuku is installed but not running"
        ShizukuStatus.PERMISSION_REQUIRED -> "Shizuku is running — permission required"
        ShizukuStatus.READY -> if (shizukuEnabled) "Active (Android/data & Android/obb unlocked)" else "Authorized — toggle on to enable"
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = "Advanced & Power Users",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )

        Card(
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Default.AdminPanelSettings,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Shizuku Access", fontWeight = FontWeight.SemiBold)
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = statusText,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = shizukuEnabled && status == ShizukuStatus.READY,
                        onCheckedChange = { checked ->
                            val current = ShizukuBridge.refreshStatus(context)
                            when {
                                !checked -> {
                                    shizukuEnabled = false
                                    ShizukuBridge.setEnabled(context, false)
                                }
                                current == ShizukuStatus.READY -> {
                                    shizukuEnabled = true
                                    ShizukuBridge.setEnabled(context, true)
                                    Toast.makeText(context, "Shizuku access enabled", Toast.LENGTH_SHORT).show()
                                }
                                current == ShizukuStatus.PERMISSION_REQUIRED -> {
                                    shizukuEnabled = true
                                    ShizukuBridge.setEnabled(context, true)
                                    ShizukuBridge.requestPermission()
                                }
                                current == ShizukuStatus.NOT_RUNNING -> {
                                    Toast.makeText(context, "Start the Shizuku service first, then try again", Toast.LENGTH_LONG).show()
                                }
                                else -> {
                                    Toast.makeText(context, "Install Shizuku to access Android/data and Android/obb", Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    )
                }

                if (status == ShizukuStatus.PERMISSION_REQUIRED) {
                    Spacer(modifier = Modifier.height(10.dp))
                    FilledTonalButton(
                        onClick = { ShizukuBridge.requestPermission() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Grant Shizuku Permission")
                    }
                } else if (status != ShizukuStatus.READY) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Grants read/write access to restricted folders like Android/data and Android/obb on Android 11+ using Shizuku (no root required).",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 15.sp
                    )
                }
            }
        }
    }
}
