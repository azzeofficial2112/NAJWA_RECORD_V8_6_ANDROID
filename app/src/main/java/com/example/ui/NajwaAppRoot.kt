package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.ManageAccounts
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.AppConstants
import com.example.data.model.PortalRole
import com.example.ui.components.DeleteTombstoneDialog
import com.example.ui.components.DualDbStatusPill
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.LogoutPendingDialog
import com.example.ui.components.NegativeBalanceDialog
import com.example.ui.components.NotaPreviewDialog
import com.example.ui.components.ReauthDialog
import com.example.ui.components.StatusPill
import com.example.ui.components.ToastBannerOverlay
import com.example.ui.screens.AccountManagementScreen
import com.example.ui.screens.ArchiveScreen
import com.example.ui.screens.AuditAndPetunjukScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.DivisiIncomeScreen
import com.example.ui.screens.EmployeePortalScreen
import com.example.ui.screens.KasBonScreen
import com.example.ui.screens.KeberangkatanScreen
import com.example.ui.screens.LedgerScreen
import com.example.ui.screens.LoginGatewayScreen
import com.example.ui.screens.MasterAkunKasKruScreen
import com.example.ui.screens.MasterCustomerScreen
import com.example.ui.screens.MasterDivisiScreen
import com.example.ui.screens.MasterKaryawanScreen
import com.example.ui.screens.MasterKasPerusahaanScreen
import com.example.ui.screens.PengeluaranAndPemasukanUmumScreen
import com.example.ui.screens.QueueManagementScreen
import com.example.ui.screens.Rekap3DivisiScreen
import com.example.ui.screens.ReportPdfScreen
import com.example.ui.screens.ServerAndDbScreen
import com.example.ui.screens.ShootingOrdersScreen
import com.example.ui.theme.LocalNajwaColors
import com.example.util.LedgerCalculator
import kotlinx.coroutines.launch

private data class NavMenuItem(
    val route: String,
    val label: String,
    val shortLabel: String,
    val icon: ImageVector,
    val section: String,
    val badgeCount: Int = 0
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NajwaAppRoot(
    state: NajwaUiState,
    viewModel: NajwaViewModel
) {
    Box(modifier = Modifier.fillMaxSize()) {
        val session = state.session
        if (session == null) {
            LoginGatewayScreen(state = state, viewModel = viewModel)
        } else {
            val isKaryawan = session.role == PortalRole.KARYAWAN
            val isOwnerOrTech = session.role == PortalRole.OWNER_CEO || session.role == PortalRole.TEKNISI_DEVELOPER
            val isTeknisi = session.role == PortalRole.TEKNISI_DEVELOPER
            val startRoute = if (isKaryawan) NajwaRoutes.MY_PORTAL else NajwaRoutes.DASHBOARD

            val navController = rememberNavController()
            val backEntry by navController.currentBackStackEntryAsState()
            val currentRoute = backEntry?.destination?.route ?: startRoute
            val drawerState = rememberDrawerState(DrawerValue.Closed)
            val scope = rememberCoroutineScope()
            var showPeriodMenu by remember { mutableStateOf(false) }

            val queueBadgeCount = state.outboxItems.size + state.pendingNotaItems.size
            val menuItems = remember(session.role, state.pendingKasBonCount, queueBadgeCount) {
                if (isKaryawan) {
                    listOf(
                        NavMenuItem(NajwaRoutes.MY_PORTAL, "Ringkasan Portal Saya", "Portal", Icons.Default.Dashboard, "PORTAL KRU"),
                        NavMenuItem(NajwaRoutes.MY_TUGAS, "Riwayat Tugas Saya", "Tugas", Icons.Default.DirectionsCar, "PORTAL KRU"),
                        NavMenuItem(NajwaRoutes.MY_KASBON, "Pengajuan Kas Bon", "Kas Bon", Icons.Default.Payments, "PORTAL KRU")
                    )
                } else {
                    buildList {
                        add(NavMenuItem(NajwaRoutes.DASHBOARD, "Dashboard Eksekutif", "Home", Icons.Default.Dashboard, "RINGKASAN"))
                        add(NavMenuItem(NajwaRoutes.SHOOTING, "1. Photo & Video Shooting", "Shooting", Icons.Default.CameraAlt, "3 DIVISI STUDIO"))
                        add(NavMenuItem(NajwaRoutes.CETAK_FOTO, "2. Cetak Foto Studio", "Cetak", Icons.Default.PhotoLibrary, "3 DIVISI STUDIO"))
                        add(NavMenuItem(NajwaRoutes.PRINTING, "3. Printing & Percetakan", "Printing", Icons.Default.Print, "3 DIVISI STUDIO"))
                        add(NavMenuItem(NajwaRoutes.PENGELUARAN, "4 & 5. Biaya & Pemasukan Umum", "Kas", Icons.Default.ReceiptLong, "3 DIVISI STUDIO"))
                        add(NavMenuItem(NajwaRoutes.REKAP_3DIV, "Rekap Laba Rugi 3 Divisi", "Laba Rugi", Icons.Default.Assessment, "3 DIVISI STUDIO"))
                        add(NavMenuItem(NajwaRoutes.KEBERANGKATAN, "Keberangkatan Kru", "Tugas", Icons.Default.DirectionsCar, "OPERASIONAL KRU"))
                        add(NavMenuItem(NajwaRoutes.KAS_BON, "Kas Bon & Persetujuan", "Kas Bon", Icons.Default.Payments, "OPERASIONAL KRU", state.pendingKasBonCount))
                        add(NavMenuItem(NajwaRoutes.BUKU_BESAR, "Buku Besar 32 Kru", "Buku Besar", Icons.Default.Book, "OPERASIONAL KRU"))
                        add(NavMenuItem(NajwaRoutes.ARSIP, "Arsip Bulanan & Tutup Buku", "Arsip", Icons.Default.Archive, "LAPORAN & MASTER"))
                        add(NavMenuItem(NajwaRoutes.LAPORAN_PDF, "Laporan PDF & Slip Kru", "Slip PDF", Icons.Default.PictureAsPdf, "LAPORAN & MASTER"))
                        add(NavMenuItem(NajwaRoutes.KARYAWAN, "Master Karyawan", "Karyawan", Icons.Default.Groups, "LAPORAN & MASTER"))
                        add(NavMenuItem(NajwaRoutes.CUSTOMER, "Master Customer", "Customer", Icons.Default.People, "LAPORAN & MASTER"))
                        if (isOwnerOrTech) {
                            add(NavMenuItem(NajwaRoutes.DIVISI, "Master Divisi", "Divisi", Icons.Default.Business, "LAPORAN & MASTER"))
                            add(NavMenuItem(NajwaRoutes.AKUN_KAS_KRU, "Master Akun Kas Kru", "Akun Kru", Icons.Default.AccountBalanceWallet, "LAPORAN & MASTER"))
                            add(NavMenuItem(NajwaRoutes.KAS_PERUSAHAAN, "Master Kas Perusahaan", "Kas PT", Icons.Default.AccountBalance, "LAPORAN & MASTER"))
                            add(NavMenuItem(NajwaRoutes.AKUN_PENGGUNA, "Akun & Kredensial PIN", "Akun", Icons.Default.ManageAccounts, "SISTEM & 2-DB"))
                            add(NavMenuItem(NajwaRoutes.AUDIT_LOG, "Audit Log & Panduan", "Audit", Icons.Default.History, "SISTEM & 2-DB"))
                        }
                        add(NavMenuItem(NajwaRoutes.ANTREAN_PERUBAHAN, "Antrean Perubahan", "Antrean", Icons.Default.CloudQueue, "SISTEM & 2-DB", queueBadgeCount))
                        if (isTeknisi) {
                            add(NavMenuItem(NajwaRoutes.SERVER_DB, "Atur LAN, Cloud & 2-DB", "LAN & Cloud", Icons.Default.Dns, "MENU TEKNISI"))
                        }
                    }
                }
            }

            val bottomTabs = remember(menuItems, isKaryawan) {
                if (isKaryawan) menuItems
                else listOfNotNull(
                    menuItems.firstOrNull { it.route == NajwaRoutes.DASHBOARD },
                    menuItems.firstOrNull { it.route == NajwaRoutes.SHOOTING },
                    menuItems.firstOrNull { it.route == NajwaRoutes.KEBERANGKATAN },
                    menuItems.firstOrNull { it.route == NajwaRoutes.KAS_BON },
                    menuItems.firstOrNull { it.route == NajwaRoutes.BUKU_BESAR }
                )
            }

            fun navigateTo(route: String) {
                if (currentRoute != route) {
                    navController.navigate(route) {
                        popUpTo(startRoute) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                }
            }

            BackHandler(enabled = currentRoute != startRoute) {
                navigateTo(startRoute)
            }

            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ModalDrawerSheet(modifier = Modifier.width(300.dp)) {
                        Column(
                            modifier = Modifier
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp)
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)) {
                                Text("Najwa Record", style = MaterialTheme.typography.titleLarge)
                                Text(session.userName, style = MaterialTheme.typography.titleSmall, color = LocalNajwaColors.current.emerald)
                                Spacer(Modifier.height(4.dp))
                                StatusPill(session.roleLabel, LocalNajwaColors.current.sky)
                            }
                            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                            var lastSection = ""
                            menuItems.forEach { item ->
                                if (item.section != lastSection) {
                                    lastSection = item.section
                                    Text(
                                        text = lastSection,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = LocalNajwaColors.current.mutedText,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                                NavigationDrawerItem(
                                    selected = currentRoute == item.route,
                                    onClick = {
                                        scope.launch { drawerState.close() }
                                        navigateTo(item.route)
                                    },
                                    icon = { Icon(item.icon, contentDescription = item.label) },
                                    label = { Text(item.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    badge = if (item.badgeCount > 0) {
                                        { Badge { Text("${item.badgeCount}") } }
                                    } else null,
                                    modifier = Modifier.testTag("drawer_item_${item.route}")
                                )
                            }

                            HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                            NavigationDrawerItem(
                                selected = false,
                                onClick = {
                                    scope.launch { drawerState.close() }
                                    viewModel.requestLogout()
                                },
                                icon = { Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Keluar") },
                                label = { Text("Keluar dari Portal") },
                                modifier = Modifier.testTag("drawer_logout_button")
                            )
                        }
                    }
                }
            ) {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val isWide = maxWidth >= 840.dp
                    Row(modifier = Modifier.fillMaxSize()) {
                        if (isWide) {
                            NavigationRail(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .statusBarsPadding()
                                    .navigationBarsPadding(),
                                header = {
                                    IconButton(onClick = { scope.launch { drawerState.open() } }) {
                                        Icon(Icons.Default.Menu, contentDescription = "Buka Menu Lengkap")
                                    }
                                }
                            ) {
                                bottomTabs.forEach { item ->
                                    NavigationRailItem(
                                        selected = currentRoute == item.route,
                                        onClick = { navigateTo(item.route) },
                                        icon = {
                                            if (item.badgeCount > 0) {
                                                BadgedBox(badge = { Badge { Text("${item.badgeCount}") } }) {
                                                    Icon(item.icon, contentDescription = item.label)
                                                }
                                            } else {
                                                Icon(item.icon, contentDescription = item.label)
                                            }
                                        },
                                        label = { Text(item.shortLabel, maxLines = 1) }
                                    )
                                }
                            }
                        }

                        Scaffold(
                            contentWindowInsets = WindowInsets(0, 0, 0, 0),
                            topBar = {
                                Surface(color = MaterialTheme.colorScheme.surface) {
                                    Column {
                                        TopAppBar(
                                            colors = TopAppBarDefaults.topAppBarColors(
                                                containerColor = MaterialTheme.colorScheme.surface
                                            ),
                                            navigationIcon = {
                                                IconButton(
                                                    onClick = { scope.launch { drawerState.open() } },
                                                    modifier = Modifier.testTag("open_drawer_button")
                                                ) {
                                                    Icon(Icons.Default.Menu, contentDescription = "Menu Navigasi")
                                                }
                                            },
                                            title = {
                                                Column {
                                                    Text(
                                                        menuItems.firstOrNull { it.route == currentRoute }?.shortLabel ?: "Najwa Record",
                                                        style = MaterialTheme.typography.titleMedium,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Box {
                                                        Row(
                                                            modifier = Modifier.clickable { showPeriodMenu = true },
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                        ) {
                                                            Icon(Icons.Default.CalendarMonth, contentDescription = null, modifier = Modifier.size(13.dp), tint = LocalNajwaColors.current.emerald)
                                                            Text(
                                                                LedgerCalculator.formatPeriodLabel(state.activePeriod),
                                                                style = MaterialTheme.typography.labelMedium,
                                                                color = LocalNajwaColors.current.emerald
                                                            )
                                                        }
                                                        DropdownMenu(
                                                            expanded = showPeriodMenu,
                                                            onDismissRequest = { showPeriodMenu = false }
                                                        ) {
                                                            AppConstants.AVAILABLE_PERIODS.take(18).forEach { (code, label) ->
                                                                DropdownMenuItem(
                                                                    text = { Text(label) },
                                                                    onClick = {
                                                                        viewModel.setActivePeriod(code)
                                                                        showPeriodMenu = false
                                                                    }
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            },
                                            actions = {
                                                DualDbStatusPill(
                                                    mesh = state.triMeshStatus,
                                                    onClick = {
                                                        if (isTeknisi) navigateTo(NajwaRoutes.SERVER_DB)
                                                        else viewModel.loadAllData()
                                                    }
                                                )
                                                IconButton(
                                                    onClick = { viewModel.loadAllData() },
                                                    modifier = Modifier.testTag("top_refresh_button")
                                                ) {
                                                    Icon(Icons.Default.Refresh, contentDescription = "Muat Ulang & Sinkron")
                                                }
                                                IconButton(
                                                    onClick = { viewModel.toggleDarkTheme() },
                                                    modifier = Modifier.testTag("top_theme_toggle")
                                                ) {
                                                    Icon(
                                                        if (state.isDarkTheme) Icons.Default.LightMode else Icons.Default.DarkMode,
                                                        contentDescription = "Ganti Tema"
                                                    )
                                                }
                                            }
                                        )
                                        if (state.isLoading || state.isSyncing) {
                                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                        }
                                    }
                                }
                            },
                            bottomBar = {
                                if (!isWide) {
                                    NavigationBar(modifier = Modifier.navigationBarsPadding()) {
                                        bottomTabs.forEach { item ->
                                            NavigationBarItem(
                                                selected = currentRoute == item.route,
                                                onClick = { navigateTo(item.route) },
                                                icon = {
                                                    if (item.badgeCount > 0) {
                                                        BadgedBox(badge = { Badge { Text("${item.badgeCount}") } }) {
                                                            Icon(item.icon, contentDescription = item.label)
                                                        }
                                                    } else {
                                                        Icon(item.icon, contentDescription = item.label)
                                                    }
                                                },
                                                label = { Text(item.shortLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                                modifier = Modifier.testTag("bottom_tab_${item.route}")
                                            )
                                        }
                                    }
                                }
                            }
                        ) { innerPadding ->
                            NavHost(
                                navController = navController,
                                startDestination = startRoute,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(innerPadding)
                            ) {
                                composable(NajwaRoutes.DASHBOARD) {
                                    DashboardScreen(state = state, viewModel = viewModel, onNavigate = ::navigateTo)
                                }
                                composable(NajwaRoutes.SHOOTING) {
                                    ShootingOrdersScreen(state = state, viewModel = viewModel)
                                }
                                composable(NajwaRoutes.CETAK_FOTO) {
                                    DivisiIncomeScreen(divisiKode = "CETAK_FOTO", state = state, viewModel = viewModel)
                                }
                                composable(NajwaRoutes.PRINTING) {
                                    DivisiIncomeScreen(divisiKode = "PRINTING", state = state, viewModel = viewModel)
                                }
                                composable(NajwaRoutes.PENGELUARAN) {
                                    PengeluaranAndPemasukanUmumScreen(state = state, viewModel = viewModel)
                                }
                                composable(NajwaRoutes.REKAP_3DIV) {
                                    Rekap3DivisiScreen(state = state)
                                }
                                composable(NajwaRoutes.KEBERANGKATAN) {
                                    KeberangkatanScreen(state = state, viewModel = viewModel)
                                }
                                composable(NajwaRoutes.KAS_BON) {
                                    KasBonScreen(state = state, viewModel = viewModel)
                                }
                                composable(NajwaRoutes.BUKU_BESAR) {
                                    LedgerScreen(state = state)
                                }
                                composable(NajwaRoutes.ARSIP) {
                                    ArchiveScreen(state = state, viewModel = viewModel)
                                }
                                composable(NajwaRoutes.LAPORAN_PDF) {
                                    ReportPdfScreen(state = state, viewModel = viewModel)
                                }
                                composable(NajwaRoutes.AKUN_PENGGUNA) {
                                    AccountManagementScreen(state = state, viewModel = viewModel)
                                }
                                composable(NajwaRoutes.KARYAWAN) {
                                    MasterKaryawanScreen(state = state, viewModel = viewModel)
                                }
                                composable(NajwaRoutes.DIVISI) {
                                    MasterDivisiScreen(state = state, viewModel = viewModel)
                                }
                                composable(NajwaRoutes.AKUN_KAS_KRU) {
                                    MasterAkunKasKruScreen(state = state)
                                }
                                composable(NajwaRoutes.CUSTOMER) {
                                    MasterCustomerScreen(state = state, viewModel = viewModel)
                                }
                                composable(NajwaRoutes.KAS_PERUSAHAAN) {
                                    MasterKasPerusahaanScreen(state = state, viewModel = viewModel)
                                }
                                composable(NajwaRoutes.SERVER_DB) {
                                    if (isTeknisi) {
                                        ServerAndDbScreen(state = state, viewModel = viewModel)
                                    } else {
                                        Box(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                                            EmptyStateCard(
                                                icon = Icons.Default.Dns,
                                                title = "Khusus Menu Teknisi",
                                                description = "Pengaturan LAN, Cloud GAS & 2-Database hanya tersedia untuk akun Teknisi / Developer."
                                            )
                                        }
                                    }
                                }
                                composable(NajwaRoutes.ANTREAN_PERUBAHAN) {
                                    if (!isKaryawan) {
                                        QueueManagementScreen(state = state, viewModel = viewModel)
                                    } else {
                                        Box(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                                            EmptyStateCard(
                                                icon = Icons.Default.CloudQueue,
                                                title = "Akses Terbatas",
                                                description = "Layar Antrean Perubahan hanya tersedia untuk Owner, Teknisi, dan Admin."
                                            )
                                        }
                                    }
                                }
                                composable(NajwaRoutes.AUDIT_LOG) {
                                    AuditAndPetunjukScreen(state = state)
                                }
                                composable(NajwaRoutes.MY_PORTAL) {
                                    EmployeePortalScreen(initialTab = 0, state = state, viewModel = viewModel)
                                }
                                composable(NajwaRoutes.MY_TUGAS) {
                                    EmployeePortalScreen(initialTab = 1, state = state, viewModel = viewModel)
                                }
                                composable(NajwaRoutes.MY_KASBON) {
                                    EmployeePortalScreen(initialTab = 2, state = state, viewModel = viewModel)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Global Dialogs & Toast Overlay
        ToastBannerOverlay(
            toast = state.toast,
            onDismiss = { viewModel.dismissToast() },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 8.dp)
        )

        state.deleteTarget?.let { target ->
            DeleteTombstoneDialog(
                target = target,
                onDismiss = { viewModel.dismissDelete() },
                onConfirm = { reason -> viewModel.confirmTombstoneDelete(reason) }
            )
        }

        state.negativeBalancePrompt?.let { prompt ->
            NegativeBalanceDialog(
                prompt = prompt,
                onDismiss = { viewModel.dismissNegativeBalancePrompt() },
                onProceed = { viewModel.confirmNegativeBalanceProceed() }
            )
        }

        state.notaPreview?.let { data ->
            NotaPreviewDialog(
                data = data,
                onDismiss = { viewModel.dismissNotaPreview() }
            )
        }

        state.logoutPendingPrompt?.let { prompt ->
            LogoutPendingDialog(
                prompt = prompt,
                onDismiss = { viewModel.dismissLogoutPendingPrompt() },
                onFlushFirst = { viewModel.flushBeforeLogout() },
                onDiscardAndLogout = { confirmText -> viewModel.forceLogoutAndDiscard(confirmText) }
            )
        }

        state.reauthPrompt?.let { prompt ->
            ReauthDialog(
                prompt = prompt,
                usernameLabel = state.session?.let { "${it.userName} (${it.roleLabel})" } ?: "Operator",
                onDismiss = { viewModel.dismissReauthPrompt() },
                onSubmitPassword = { password -> viewModel.submitReauth(password) }
            )
        }
    }
}
