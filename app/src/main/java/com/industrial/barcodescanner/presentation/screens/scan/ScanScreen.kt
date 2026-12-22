package com.industrial.barcodescanner.presentation.screens.scan

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.view.LifecycleCameraController
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import com.google.mlkit.vision.barcode.common.Barcode
import com.industrial.barcodescanner.R
import com.industrial.barcodescanner.domain.model.ScannedItem
import com.industrial.barcodescanner.presentation.components.BottomNavigationBar
import com.industrial.barcodescanner.presentation.screens.scan.components.BarcodeScannerOverlay
import com.industrial.barcodescanner.presentation.screens.scan.components.ScannerInactiveOverlay
import com.industrial.barcodescanner.presentation.screens.scan.components.ScannerView
import com.industrial.barcodescanner.presentation.screens.scan.viewmodel.ScanViewModel
import com.industrial.barcodescanner.presentation.theme.CyanAccent
import com.industrial.barcodescanner.presentation.theme.ErrorRed
import com.industrial.barcodescanner.presentation.theme.GreenAccent
import com.industrial.barcodescanner.presentation.theme.OrangeAccent
import com.industrial.barcodescanner.presentation.theme.SubtleGray
import com.industrial.barcodescanner.presentation.theme.SurfaceDark
import com.industrial.barcodescanner.presentation.theme.SurfaceVariant
import com.industrial.barcodescanner.presentation.theme.YellowAccent
import com.industrial.barcodescanner.utils.LanguageManager
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanScreen(
    navController: NavController,
    viewModel: ScanViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val cameraController = remember { LifecycleCameraController(context) }
    val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var isCameraBound by remember { mutableStateOf(false) }

    val uiState by viewModel.uiState.collectAsState()
    val recentScans by viewModel.recentScans.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scannerInactive = uiState.scannerInactive
    val cameraAreaWeight = if (uiState.showManualMode) 0.38f else 0.22f
    val listAreaWeight = 1f - cameraAreaWeight

    val cameraPermissionDeniedMsg = stringResource(R.string.camera_permission_required)
    val failedToStartCameraFormat = stringResource(R.string.failed_to_start_camera_format)
    val duplicateNotice = stringResource(R.string.duplicate_kept_separate)

    LaunchedEffect(uiState.duplicateNotice) {
        if (uiState.duplicateNotice) {
            snackbarHostState.showSnackbar(duplicateNotice)
            viewModel.clearDuplicateNotice()
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        hasCameraPermission = isGranted
        cameraError = if (isGranted) null else cameraPermissionDeniedMsg
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    LaunchedEffect(hasCameraPermission, scannerInactive, lifecycleOwner) {
        if (hasCameraPermission && !scannerInactive && !isCameraBound) {
            try {
                cameraController.cameraSelector = cameraSelector
                cameraController.bindToLifecycle(lifecycleOwner)
                isCameraBound = true
                cameraError = null
                viewModel.startScanner()
            } catch (e: Exception) {
                cameraError = failedToStartCameraFormat.format(e.message)
                isCameraBound = false
            }
        }
    }

    LaunchedEffect(scannerInactive) {
        if (scannerInactive && isCameraBound) {
            try { cameraController.unbind() } catch (_: Exception) {}
            isCameraBound = false
        } else if (!scannerInactive && !isCameraBound && hasCameraPermission) {
            try {
                cameraController.cameraSelector = cameraSelector
                cameraController.bindToLifecycle(lifecycleOwner)
                isCameraBound = true
                cameraError = null
                viewModel.startScanner()
            } catch (e: Exception) {
                cameraError = failedToStartCameraFormat.format(e.message)
                isCameraBound = false
            }
        }
    }

    // CameraX automatically disables the torch when unbound. Reapply the user's
    // choice whenever the camera returns from idle/manual mode to active scanning.
    LaunchedEffect(isCameraBound, uiState.torchEnabled) {
        if (isCameraBound) {
            try { cameraController.enableTorch(uiState.torchEnabled) } catch (_: Exception) {}
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            try { cameraController.enableTorch(false) } catch (_: Exception) {}
            try { if (isCameraBound) cameraController.unbind() } catch (_: Exception) {}
            viewModel.stopScanner()
        }
    }

    // Dialogs are showing — hide both action buttons
    val dialogsShowing = uiState.showTagTypeDialog ||
        uiState.showCopiesDialog ||
        uiState.showDuplicateDialog ||
        uiState.showEditDialog ||
        uiState.showDeleteConfirmDialog

    // Camera FAB: only when scanner is inactive and no dialogs/manual mode
    val showCameraFab = scannerInactive && !dialogsShowing && !uiState.showManualMode

    // Manual mode button: visible whenever no dialogs are showing (incl. when camera active)
    val showManualButton = !dialogsShowing

    // ── Language-aware product name for dialogs ──────────────────────────────
    val isArabic = LanguageManager.isArabic()
    val pendingDisplayName = viewModel.pendingDisplayName(isArabic)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = { BottomNavigationBar(navController) },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (showManualButton) {
                Column(
                    modifier = Modifier.imePadding(),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // ── Flashlight (camera scan mode only) ───────────────────
                    if (!uiState.showManualMode) {
                        SmallFloatingActionButton(
                            onClick = viewModel::toggleTorch,
                            containerColor = if (uiState.torchEnabled) YellowAccent else SurfaceVariant,
                            contentColor = if (uiState.torchEnabled) Color.Black else MaterialTheme.colorScheme.onSurfaceVariant
                        ) {
                            Icon(
                                imageVector = if (uiState.torchEnabled) Icons.Filled.FlashOn else Icons.Filled.FlashOff,
                                contentDescription = stringResource(
                                    if (uiState.torchEnabled) R.string.flash_off else R.string.flash_on
                                )
                            )
                        }
                    }

                    // ── Manual entry / camera return switch ──────────────────
                    SmallFloatingActionButton(
                        onClick = {
                            if (uiState.showManualMode) viewModel.exitManualMode()
                            else viewModel.enterManualMode()
                        },
                        containerColor = if (uiState.showManualMode) OrangeAccent else CyanAccent,
                        contentColor = Color.Black
                    ) {
                        Icon(
                            imageVector = if (uiState.showManualMode) {
                                Icons.Filled.PhotoCamera
                            } else {
                                Icons.Filled.Keyboard
                            },
                            contentDescription = if (uiState.showManualMode)
                                stringResource(R.string.manual_mode_exit)
                            else
                                stringResource(R.string.manual_mode_enter)
                        )
                    }

                    // ── Camera / restart scanner button ──────────────────────
                    if (showCameraFab) {
                        FloatingActionButton(
                            onClick = { viewModel.restartScanner() },
                            containerColor = GreenAccent,
                            contentColor = Color(0xFF002200)
                        ) {
                            Icon(Icons.Filled.PhotoCamera, contentDescription = stringResource(R.string.scan))
                        }
                    }
                }
            }
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            // ── Camera area ───────────────────────────────────────────────
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(cameraAreaWeight)
                    .background(Color.Black)
            ) {
                when {
                    // ── Manual barcode entry mode ─────────────────────────
                    uiState.showManualMode -> {
                        ManualBarcodeInputBox(
                            onBarcodeEntered = { viewModel.onManualBarcodeEntered(it) },
                            onDismiss        = { viewModel.exitManualMode() },
                            modifier         = Modifier.fillMaxSize()
                        )
                    }
                    !hasCameraPermission -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(stringResource(R.string.camera_permission_required), color = Color.White)
                                Spacer(Modifier.height(8.dp))
                                Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                                    Text(stringResource(R.string.grant_permission))
                                }
                            }
                        }
                    }
                    cameraError != null -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(cameraError ?: "", color = Color.White)
                                Spacer(Modifier.height(8.dp))
                                Button(onClick = {
                                    cameraError = null
                                    isCameraBound = false
                                    if (hasCameraPermission) viewModel.restartScanner()
                                    else permissionLauncher.launch(Manifest.permission.CAMERA)
                                }) { Text(stringResource(R.string.retry)) }
                            }
                        }
                    }
                    scannerInactive -> {
                        ScannerInactiveOverlay(
                            onClick         = { viewModel.restartScanner() },
                            modifier        = Modifier.fillMaxSize(),
                            detectedBarcode = uiState.detectedBarcode,
                            productName     = pendingDisplayName
                        )
                    }
                    else -> {
                        Box(modifier = Modifier.fillMaxSize()) {
                            ScannerView(
                                cameraController = cameraController,
                                onBarcodeScanned = { barcode ->
                                    // Accept all common retail/logistics formats:
                                    //  • EAN-13 / EAN-8   — standard consumer barcodes
                                    //  • UPC-A / UPC-E    — North-American consumer barcodes
                                    //  • Code 128          — store-printed price stickers, carton labels
                                    //  • Code 39 / Code 93 — logistics & warehouse labels
                                    //  • ITF (Interleaved 2-of-5) — outer carton / pallet barcodes
                                    if (barcode.format in setOf(
                                            Barcode.FORMAT_EAN_13,
                                            Barcode.FORMAT_EAN_8,
                                            Barcode.FORMAT_UPC_A,
                                            Barcode.FORMAT_UPC_E,
                                            Barcode.FORMAT_CODE_128,
                                            Barcode.FORMAT_CODE_39,
                                            Barcode.FORMAT_CODE_93,
                                            Barcode.FORMAT_ITF,
                                            Barcode.FORMAT_AZTEC
                                        )) {
                                        viewModel.onBarcodeScanned(barcode.rawValue ?: return@ScannerView)
                                    }
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                            BarcodeScannerOverlay(modifier = Modifier.fillMaxSize())
                        }
                    }
                }
            }

            // ── Recent scans list ─────────────────────────────────────────
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(listAreaWeight)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(top = 8.dp, bottom = 8.dp)
            ) {
                items(recentScans, key = { it.id }) { item ->
                    RecentScanCard(
                        item = item,
                        onEdit = { viewModel.requestEdit(item) },
                        onDelete = { viewModel.requestDelete(item) }
                    )
                }
                if (recentScans.isEmpty()) {
                    item {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text(
                                stringResource(R.string.no_recent_scans),
                                style = MaterialTheme.typography.bodyMedium.copy(color = SubtleGray)
                            )
                        }
                    }
                }
            }
        }
    }

    // ── Scan-flow dialogs (Tag Type → Unit Type → Copies) ────────────────────
    if (uiState.showTagTypeDialog) {
        TagTypePickerDialog(
            initialTagType = uiState.pendingTagType,
            productName = pendingDisplayName,
            barcode = uiState.pendingBarcode,
            onConfirm = { viewModel.onTagTypeSelected(it) },
            onDismiss = { viewModel.cancelPendingScan() }
        )
    }

    if (uiState.showCopiesDialog) {
        CopiesPickerDialog(
            initialCopies = uiState.pendingCopies,
            productName = pendingDisplayName,
            barcode = uiState.pendingBarcode,
            onConfirm = { viewModel.onCopiesSelected(it) },
            onDismiss = { viewModel.cancelPendingScan() }
        )
    }

    if (uiState.showEditDialog) {
        val editDisplayName = if (isArabic) {
            uiState.editProductNameArabic?.takeIf { it.isNotBlank() } ?: uiState.editProductName
        } else {
            uiState.editProductName?.takeIf { it.isNotBlank() } ?: uiState.editProductNameArabic
        }
        EditScanItemDialog(
            barcode = uiState.editBarcode,
            itemCode = uiState.editItemCode,
            productName = editDisplayName,
            tagType = uiState.editTagType,
            unitType = uiState.editUnitType,
            copies = uiState.editCopies,
            onTagTypeClick = { viewModel.openEditTagPicker() },
            onUnitTypeClick = { viewModel.openEditUnitPicker() },
            onCopiesClick = { viewModel.openEditCopiesPicker() },
            onConfirm = { viewModel.confirmEdit() },
            onDismiss = { viewModel.dismissEditDialog() }
        )

        if (uiState.showEditTagPicker) {
            TagTypePickerDialog(
                initialTagType = uiState.editTagType,
                productName = editDisplayName,
                barcode = uiState.editBarcode,
                onConfirm = { viewModel.onEditTagTypeSelected(it) },
                onDismiss = { viewModel.dismissEditPickers() }
            )
        }
        if (uiState.showEditUnitPicker) {
            UnitTypePickerDialog(
                initialUnitType = uiState.editUnitType,
                productName = editDisplayName,
                barcode = uiState.editBarcode,
                onConfirm = { viewModel.onEditUnitTypeSelected(it) },
                onDismiss = { viewModel.dismissEditPickers() }
            )
        }
        if (uiState.showEditCopiesPicker) {
            CopiesPickerDialog(
                initialCopies = uiState.editCopies,
                productName = editDisplayName,
                barcode = uiState.editBarcode,
                onConfirm = { viewModel.onEditCopiesSelected(it) },
                onDismiss = { viewModel.dismissEditPickers() }
            )
        }
    }

    if (uiState.showDeleteConfirmDialog) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissDeleteDialog() },
            title = { Text(stringResource(R.string.delete_item)) },
            text = { Text(stringResource(R.string.delete_scan_confirm)) },
            confirmButton = {
                TextButton(onClick = { viewModel.confirmDelete() }) {
                    Text(stringResource(R.string.delete), color = ErrorRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissDeleteDialog() }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

// ── Manual barcode input box (replaces camera area in manual mode) ────────

@Composable
private fun ManualBarcodeInputBox(
    onBarcodeEntered: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    var barcodeText by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val pleaseEnterBarcodeMsg = stringResource(R.string.please_enter_barcode)

    // Pop the number pad the moment this enters composition.
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
        keyboardController?.show()
    }

    val handleDone = {
        val trimmed = barcodeText.trim()
        if (trimmed.isEmpty()) {
            error = pleaseEnterBarcodeMsg
        } else {
            keyboardController?.hide()
            onBarcodeEntered(trimmed)
        }
    }

    Box(
        modifier = modifier
            .background(Color(0xFF0D0D0D))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = stringResource(R.string.manual_entry),
                style = MaterialTheme.typography.labelMedium.copy(color = CyanAccent),
                fontWeight = FontWeight.Bold
            )
            OutlinedTextField(
                value = barcodeText,
                onValueChange = { v ->
                    // Only allow digits — no decimals, no letters
                    if (v.all { it.isDigit() }) {
                        barcodeText = v
                        error = null
                    }
                },
                label = { Text(stringResource(R.string.barcode_label), color = SubtleGray) },
                singleLine = true,
                isError = error != null,
                supportingText = { error?.let { Text(it, color = ErrorRed) } },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,   // digits only — no decimal key
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { handleDone() }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor  = CyanAccent,
                    unfocusedBorderColor = SubtleGray,
                    focusedTextColor    = Color.White,
                    unfocusedTextColor  = Color.White,
                    cursorColor         = CyanAccent
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
            )
            // No Save button — Enter/Done on the number pad is the only way to submit.
            // A Cancel link lets the user go back to camera mode.
            TextButton(onClick = {
                keyboardController?.hide()
                onDismiss()
            }) {
                Text(stringResource(R.string.cancel), color = SubtleGray)
            }
        }
    }
}

// ── Recent scan card ──────────────────────────────────────────────────────

@Composable
private fun RecentScanCard(
    item: ScannedItem,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
        shape = RoundedCornerShape(10.dp),
        elevation = CardDefaults.cardElevation(2.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onEdit) {
                Icon(
                    Icons.Default.Edit,
                    contentDescription = stringResource(R.string.edit),
                    tint = CyanAccent,
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = stringResource(R.string.delete),
                    tint = ErrorRed,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                // Line 1: Barcode  •  ItemCode (if available)
                Text(
                    text = if (item.itemCode != null) "${item.barcode}   •   ${item.itemCode}"
                           else item.barcode,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        color = CyanAccent,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
                // Line 2: Product name (if known) — in the app's current language
                val productDisplayName = if (LanguageManager.isArabic()) {
                    item.productNameArabic?.takeIf { it.isNotBlank() }
                        ?: item.productName?.takeIf { it.isNotBlank() }
                } else {
                    item.productName?.takeIf { it.isNotBlank() }
                        ?: item.productNameArabic?.takeIf { it.isNotBlank() }
                }
                if (!productDisplayName.isNullOrBlank()) {
                    Text(
                        text = productDisplayName,
                        style = MaterialTheme.typography.bodySmall.copy(color = Color.White),
                        maxLines = 1
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = stringResource(R.string.tag_type_format, item.tagType),
                        style = MaterialTheme.typography.bodySmall.copy(color = GreenAccent)
                    )
                    Text(
                        text = stringResource(R.string.unit_type_format, item.unitType),
                        style = MaterialTheme.typography.bodySmall.copy(color = OrangeAccent)
                    )
                    Text(
                        text = stringResource(R.string.copies_format, item.copies),
                        style = MaterialTheme.typography.bodySmall.copy(color = CyanAccent)
                    )
                }
                Text(
                    text = formatTimestamp(item.createdAt),
                    style = MaterialTheme.typography.bodySmall.copy(color = SubtleGray)
                )
            }
        }
    }
}

// ── Edit dialog ───────────────────────────────────────────────────────────

@Composable
private fun EditScanItemDialog(
    barcode: String,
    itemCode: String?,
    productName: String?,
    tagType: String,
    unitType: String,
    copies: Int,
    onTagTypeClick: () -> Unit,
    onUnitTypeClick: () -> Unit,
    onCopiesClick: () -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.edit_item), style = MaterialTheme.typography.titleMedium.copy(color = CyanAccent)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!productName.isNullOrBlank()) {
                    Text(text = productName, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
                }
                if (!itemCode.isNullOrBlank()) {
                    Text(text = stringResource(R.string.item_code_format, itemCode), style = MaterialTheme.typography.bodySmall.copy(color = SubtleGray))
                }
                Text(text = stringResource(R.string.barcode_format, barcode), style = MaterialTheme.typography.bodyMedium.copy(color = SubtleGray))

                EditFieldRow(label = stringResource(R.string.tag_type_label), value = tagType, onClick = onTagTypeClick)
                EditFieldRow(label = stringResource(R.string.unit_type_label), value = unitType, onClick = onUnitTypeClick)
                EditFieldRow(label = stringResource(R.string.copies_label), value = copies.toString(), onClick = onCopiesClick)
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.save), color = GreenAccent) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
private fun EditFieldRow(label: String, value: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(SurfaceDark, RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .then(Modifier.clickableRow(onClick)),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium.copy(color = SubtleGray))
        Text(value, style = MaterialTheme.typography.titleMedium.copy(color = CyanAccent, fontWeight = FontWeight.Bold))
    }
}

private fun Modifier.clickableRow(onClick: () -> Unit): Modifier =
    this.then(Modifier.clickable(onClick = onClick))

private fun formatTimestamp(timestamp: Long): String =
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
        .format(LocalDateTime.ofInstant(Instant.ofEpochMilli(timestamp), ZoneId.systemDefault()))
