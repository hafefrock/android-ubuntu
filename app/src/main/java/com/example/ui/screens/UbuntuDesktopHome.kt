package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.os.UbuntuBrandColors

@Composable
fun UbuntuDesktopHome(
    onOpenTerminal: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val panel = Color(0xE91B151F)
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(0xFF4B1837), Color(0xFF2B1834), Color(0xFF171821)),
                    start = androidx.compose.ui.geometry.Offset.Zero,
                    end = androidx.compose.ui.geometry.Offset(1000f, 1600f)
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(panel)
                    .height(42.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Activities", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                Text("Ubuntu · Android", color = Color(0xFFE9DCE9), fontSize = 12.sp)
                Spacer(Modifier.width(12.dp))
                Text("●  Rootless", color = Color(0xFFB9E6A4), fontSize = 11.sp)
            }

            Row(Modifier.weight(1f).fillMaxWidth()) {
                Column(
                    Modifier.padding(start = 14.dp, top = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    DesktopShortcut("Terminal", Icons.Rounded.Terminal, Color(0xFFE95420), onOpenTerminal)
                    DesktopShortcut("Berkas", Icons.Rounded.Folder, Color(0xFFFFC857)) {
                        onShowMessage("Pengelola berkas Ubuntu belum tersedia. Gunakan aplikasi Berkas Android.")
                    }
                    DesktopShortcut("Aplikasi", Icons.Rounded.Apps, Color(0xFFFF8B55)) {
                        onShowMessage("Aplikasi Linux grafis tidak dijalankan; lingkungan ini menggunakan PRoot CLI.")
                    }
                }
                Column(
                    Modifier.fillMaxSize().padding(horizontal = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Surface(color = Color(0x1FFFFFFF), shape = RoundedCornerShape(28.dp)) {
                        Column(
                            Modifier.padding(horizontal = 24.dp, vertical = 22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Surface(color = Color(0xFFE95420), shape = CircleShape, modifier = Modifier.size(68.dp)) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text("●", color = Color.White, fontSize = 35.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            Spacer(Modifier.height(16.dp))
                            Text("Ubuntu", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                            Text("Ubuntu 24.04 · kernel Android", color = Color(0xFFE7DCE8), fontSize = 13.sp)
                            Spacer(Modifier.height(10.dp))
                            Text(
                                "Tampilan desktop native Android. Perintah Linux berjalan di PRoot tanpa root perangkat.",
                                color = Color(0xFFD2C6D5), fontSize = 12.sp, textAlign = TextAlign.Center,
                                lineHeight = 18.sp
                            )
                            Spacer(Modifier.height(18.dp))
                            Surface(
                                color = Color(0xFFE95420),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.clickable(onClick = onOpenTerminal)
                            ) {
                                Row(Modifier.padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.Terminal, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Buka Terminal", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                }
                            }
                        }
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(color = panel, shape = RoundedCornerShape(20.dp)) {
                    Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DockItem(Icons.Rounded.Terminal, "Terminal", Color(0xFFE95420), onOpenTerminal)
                        DockItem(Icons.Rounded.Folder, "Berkas", Color(0xFFFFC857)) {
                            onShowMessage("Gunakan pengelola berkas Android untuk penyimpanan perangkat.")
                        }
                        DockItem(Icons.Rounded.Android, "Android", Color(0xFF8AE234)) {
                            onShowMessage("Ubuntu berjalan di dalam Android; kernel dan layanan perangkat tetap milik Android.")
                        }
                        DockItem(Icons.Rounded.Settings, "Setelan", Color(0xFFD5C9D8)) {
                            onShowMessage("Setelan aplikasi tersedia dari kontrol Android.")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopShortcut(label: String, icon: ImageVector, tint: Color, onClick: () -> Unit) {
    Column(
        Modifier.width(68.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(5.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(color = Color(0x26FFFFFF), shape = RoundedCornerShape(16.dp), modifier = Modifier.size(48.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(27.dp))
            }
        }
        Spacer(Modifier.height(5.dp))
        Text(label, color = Color.White, fontSize = 11.sp, textAlign = TextAlign.Center, maxLines = 1)
    }
}

@Composable
private fun DockItem(icon: ImageVector, label: String, tint: Color, onClick: () -> Unit) {
    Column(
        Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(25.dp))
        Box(Modifier.padding(top = 3.dp).size(4.dp).clip(CircleShape).background(Color(0xFFFFB08D)))
    }
}
