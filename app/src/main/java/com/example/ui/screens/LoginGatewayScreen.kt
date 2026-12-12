package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.data.AppConstants
import com.example.data.model.DatabaseMode
import com.example.data.model.PortalRole
import com.example.ui.NajwaUiState
import com.example.ui.NajwaViewModel
import com.example.ui.components.DualDbStatusPill
import com.example.ui.components.StatusPill
import com.example.ui.components.StudioCard
import com.example.ui.theme.LocalNajwaColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LoginGatewayScreen(
    state: NajwaUiState,
    viewModel: NajwaViewModel
) {
    val ext = LocalNajwaColors.current
    var selectedRole by remember { mutableStateOf(PortalRole.OWNER_CEO) }
    var username by remember { mutableStateOf("owner") }
    var password by remember { mutableStateOf("") }
    var showPass by remember { mutableStateOf(false) }
    var sandboxMode by remember { mutableStateOf(false) }
    var showClaimDialog by remember { mutableStateOf(false) }
    var showOwnerResetDialog by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 580.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Hero Banner Card
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Image(
                        painter = painterResource(id = R.drawable.img_studio_hero),
                        contentDescription = "Najwa Record Studio Banner",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(176.dp)
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color(0xAA080B12),
                                        Color(0xEE080B12)
                                    )
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatusPill("V${AppConstants.CURRENT_APP_VERSION}", ext.emerald)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                DualDbStatusPill(
                                    mesh = state.triMeshStatus,
                                    onClick = { viewModel.refreshBootstrapAndPing() }
                                )
                                IconButton(
                                    onClick = { viewModel.toggleDarkTheme() },
                                    modifier = Modifier.testTag("login_theme_toggle")
                                ) {
                                    Icon(
                                        if (state.isDarkTheme) Icons.Default.LightMode else Icons.Default.DarkMode,
                                        contentDescription = "Ganti Tema",
                                        tint = Color.White
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "Najwa Record",
                            style = MaterialTheme.typography.displaySmall,
                            color = Color.White
                        )
                        Text(
                            text = "Sistem Produksi 3 Divisi, Kas Bon & Buku Besar 32 Kru (2-Database Sync)",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFCBD5E1)
                        )
                    }
                }
            }

            if (state.bootstrapCheck?.needsInitialClaim == true) {
                StudioCard(
                    containerColor = ext.amberContainer.copy(alpha = 0.25f),
                    borderColor = ext.amber.copy(alpha = 0.6f)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                "Aktivasi Awal Sistem Diperlukan",
                                style = MaterialTheme.typography.titleSmall,
                                color = ext.amber
                            )
                            Text(
                                "Belum ada password Owner & Teknisi yang diklaim di ${state.bootstrapCheck.source}.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Button(
                            onClick = { showClaimDialog = true },
                            modifier = Modifier.testTag("open_initial_claim_button")
                        ) {
                            Text("Aktivasi")
                        }
                    }
                }
            }

            // Login Card
            StudioCard {
                Text("Portal Masuk Pengguna", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Pilih peran portal lalu masukkan kredensial Anda.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.mutedText
                )
                Spacer(Modifier.height(12.dp))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        Triple(PortalRole.OWNER_CEO, "Owner / CEO", Icons.Default.AdminPanelSettings),
                        Triple(PortalRole.ADMIN, "Admin Studio", Icons.Default.Badge),
                        Triple(PortalRole.KARYAWAN, "Karyawan", Icons.Default.Person),
                        Triple(PortalRole.TEKNISI_DEVELOPER, "Teknisi", Icons.Default.Build)
                    ).forEach { (role, label, icon) ->
                        FilterChip(
                            selected = selectedRole == role,
                            onClick = {
                                selectedRole = role
                                username = when (role) {
                                    PortalRole.OWNER_CEO -> "owner"
                                    PortalRole.TEKNISI_DEVELOPER -> "develover"
                                    PortalRole.ADMIN -> "admin"
                                    PortalRole.KARYAWAN -> ""
                                }
                            },
                            label = { Text(label) },
                            leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            modifier = Modifier.testTag("role_chip_${role.name.lowercase()}")
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = {
                        Text(if (selectedRole == PortalRole.KARYAWAN) "ID Karyawan / Username (cth: NJR0001)" else "Username Operator")
                    },
                    leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("login_username_input")
                )

                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password / PIN") },
                    leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                    trailingIcon = {
                        IconButton(onClick = { showPass = !showPass }) {
                            Icon(
                                if (showPass) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = "Tampilkan Password"
                            )
                        }
                    },
                    visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("login_password_input")
                )

                if (AppConstants.isSandboxModeAllowed()) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.small)
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Mode Sandbox Lokal (Offline)", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Uji coba penuh di database Room perangkat tanpa server",
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.mutedText
                            )
                        }
                        Switch(
                            checked = sandboxMode,
                            onCheckedChange = { sandboxMode = it },
                            modifier = Modifier.testTag("login_sandbox_switch")
                        )
                    }
                }

                if (!state.loginError.isNullOrBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        color = ext.roseContainer.copy(alpha = 0.4f),
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, ext.rose.copy(alpha = 0.5f))
                    ) {
                        Text(
                            text = state.loginError,
                            color = ext.rose,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp)
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = {
                        viewModel.login(
                            role = selectedRole,
                            username = username,
                            password = password,
                            dbMode = state.settings.activeDbMode,
                            apiKey = "",
                            sandboxMode = AppConstants.isSandboxModeAllowed() && sandboxMode
                        )
                    },
                    enabled = !state.isLoginBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("login_submit_button")
                ) {
                    if (state.isLoginBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.RocketLaunch, contentDescription = null)
                        Spacer(Modifier.size(8.dp))
                        Text("Masuk ke Sistem")
                    }
                }

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Start
                ) {
                    TextButton(
                        onClick = { showOwnerResetDialog = true },
                        modifier = Modifier.testTag("open_owner_reset_button")
                    ) {
                        Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("Buat / Reset Owner")
                    }
                }
            }

            // Connection summary card
            StudioCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Status 2-Database", style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = { viewModel.refreshBootstrapAndPing() }, modifier = Modifier.testTag("login_ping_button")) {
                        Icon(Icons.Default.Refresh, contentDescription = "Uji Koneksi")
                    }
                }
                Text(
                    state.triMeshStatus.bannerText,
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.mutedText
                )
                Spacer(Modifier.height(8.dp))
                state.dbHealthList.forEach { info ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                            Icon(
                                if (info.mode == com.example.data.model.DatabaseMode.LOCAL_SERVER) Icons.Default.Dns else Icons.Default.CloudQueue,
                                contentDescription = null,
                                tint = if (info.connected) ext.emerald else ext.mutedText,
                                modifier = Modifier.size(18.dp)
                            )
                            Column {
                                Text(info.label, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
                                Text(info.detail, style = MaterialTheme.typography.bodySmall, color = ext.mutedText)
                            }
                        }
                        StatusPill(
                            if (info.connected) "${info.latencyMs}ms" else "Offline",
                            if (info.connected) ext.emerald else ext.rose
                        )
                    }
                }
                val localOffline = state.dbHealthList.any { it.mode == DatabaseMode.LOCAL_SERVER && !it.connected }
                if (localOffline) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Tips koneksi kantor: pastikan HP dan komputer kasir (PC 1) memakai jaringan Wi-Fi yang sama, serta program server PC 1 sedang aktif.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.amber
                    )
                }
            }
        }
    }

    if (showClaimDialog) {
        InitialClaimDialog(
            isBusy = state.isLoginBusy,
            onDismiss = { showClaimDialog = false },
            onSubmit = { oUser, oPass, tUser, tPass ->
                viewModel.claimInitialCredentials(oUser, oPass, tUser, tPass) {
                    showClaimDialog = false
                    selectedRole = PortalRole.OWNER_CEO
                    username = oUser
                }
            }
        )
    }

    if (showOwnerResetDialog) {
        OwnerResetDialog(
            isBusy = state.isLoginBusy,
            onDismiss = { showOwnerResetDialog = false },
            onSubmit = { code, u, p, nama ->
                viewModel.resetOrCreateOwner(code, u, p, nama) {
                    showOwnerResetDialog = false
                    selectedRole = PortalRole.OWNER_CEO
                    username = u
                }
            }
        )
    }
}

@Composable
private fun InitialClaimDialog(
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (String, String, String, String) -> Unit
) {
    var ownerUser by remember { mutableStateOf("owner") }
    var ownerPass by remember { mutableStateOf("") }
    var techUser by remember { mutableStateOf("develover") }
    var techPass by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Aktivasi Kredensial Awal", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Tetapkan password awal (min. 8 karakter) untuk Owner/CEO dan Teknisi.",
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalNajwaColors.current.mutedText
                )
                OutlinedTextField(
                    value = ownerUser,
                    onValueChange = { ownerUser = it },
                    label = { Text("Username Owner") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = ownerPass,
                    onValueChange = { ownerPass = it },
                    label = { Text("Password Owner (min 8 karakter)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("claim_owner_pass_input")
                )
                OutlinedTextField(
                    value = techUser,
                    onValueChange = { techUser = it },
                    label = { Text("Username Teknisi") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = techPass,
                    onValueChange = { techPass = it },
                    label = { Text("Password Teknisi (min 8 karakter)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("claim_tech_pass_input")
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Batal") }
                    Button(
                        onClick = { onSubmit(ownerUser, ownerPass, techUser, techPass) },
                        enabled = !isBusy && ownerPass.length >= 8 && techPass.length >= 8,
                        modifier = Modifier.testTag("submit_initial_claim_button")
                    ) {
                        Text("Aktifkan Sekarang")
                    }
                }
            }
        }
    }
}

@Composable
private fun OwnerResetDialog(
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (String, String, String, String) -> Unit
) {
    var code by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("owner") }
    var password by remember { mutableStateOf("") }
    var nama by remember { mutableStateOf("Ahmad Kosim (Owner)") }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Buat / Setel Ulang Akun Owner", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Masukkan kode verifikasi keamanan server/GAS untuk memulihkan akun Owner.",
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalNajwaColors.current.mutedText
                )
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it },
                    label = { Text("Kode Verifikasi Keamanan") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("owner_reset_code_input")
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Username Owner") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = nama,
                    onValueChange = { nama = it },
                    label = { Text("Nama Lengkap Owner") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password Baru (min 8 karakter)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("owner_reset_pass_input")
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Batal") }
                    Button(
                        onClick = { onSubmit(code, username, password, nama) },
                        enabled = !isBusy && code.isNotBlank() && password.length >= 8,
                        modifier = Modifier.testTag("submit_owner_reset_button")
                    ) {
                        Text("Simpan Owner")
                    }
                }
            }
        }
    }
}
