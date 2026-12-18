package com.goharmarket.app

import android.Manifest
import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { GoharApp() }
    }
}

private enum class Page { HOME, REGISTER, INVOICE }

@Composable
fun GoharApp() {
    val context = LocalContext.current
    val dao = remember { MarketDatabase.get(context).products() }
    val products by dao.observeAll().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf(Page.HOME) }
    var scanned by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<Product?>(null) }
    var name by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    var invoice by remember { mutableStateOf(listOf<Pair<Product, Int>>()) }
    var message by remember { mutableStateOf("") }

    MaterialTheme(colorScheme = lightColorScheme(primary = androidx.compose.ui.graphics.Color(0xFF176B48))) {
        Scaffold(
            topBar = {
                TopAppBarCompat(
                    title = when(page) { Page.HOME -> "گهر مارکت"; Page.REGISTER -> "ثبت کالا"; Page.INVOICE -> "فاکتور خرید" },
                    onBack = { page = Page.HOME }
                )
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when(page) {
                    Page.HOME -> {
                        Text("مدیریت فروشگاه", style = MaterialTheme.typography.headlineSmall)
                        Text("نسخه آفلاین؛ اطلاعات کالاها روی همین گوشی ذخیره می‌شود.")
                        Button(onClick = { page = Page.REGISTER }, modifier = Modifier.fillMaxWidth().height(64.dp), shape = RoundedCornerShape(14.dp)) {
                            Icon(Icons.Default.AddBox, null); Spacer(Modifier.width(8.dp)); Text("ثبت کالا")
                        }
                        Button(onClick = { page = Page.INVOICE }, modifier = Modifier.fillMaxWidth().height(64.dp), shape = RoundedCornerShape(14.dp)) {
                            Icon(Icons.Default.QrCodeScanner, null); Spacer(Modifier.width(8.dp)); Text("فاکتور و اسکن کالا")
                        }
                        Text("تعداد کالاهای ثبت‌شده: ${products.size}")
                    }
                    Page.REGISTER -> {
                        Text("ابتدا بارکد را با دوربین اسکن کن؛ سپس نام و قیمت را وارد کن.")
                        ScannerView(onScanned = { code ->
                            scanned = code
                            scope.launch {
                                val old = dao.find(code)
                                name = old?.name ?: ""
                                price = old?.price?.toString() ?: ""
                                message = if(old != null) "این کالا قبلاً ثبت شده؛ اطلاعاتش بارگذاری شد." else "بارکد خوانده شد."
                            }
                        })
                        OutlinedTextField(value = scanned, onValueChange = { scanned = it }, label = { Text("بارکد") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("نام کالا") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        OutlinedTextField(value = price, onValueChange = { price = it.filter(Char::isDigit) }, label = { Text("قیمت به تومان") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(), singleLine = true)
                        Button(onClick = {
                            val p = price.toLongOrNull()
                            if(scanned.isBlank() || name.isBlank() || p == null) message = "بارکد، نام و قیمت معتبر را وارد کن."
                            else scope.launch { dao.save(Product(scanned, name.trim(), p)); message = "کالا ذخیره شد." }
                        }, modifier = Modifier.fillMaxWidth()) { Text("ذخیره کالا") }
                        Text(message)
                    }
                    Page.INVOICE -> {
                        Text("بارکد کالاها را پشت سر هم اسکن کن؛ دوربین بعد از هر اسکن باز می‌ماند.")
                        ScannerView(onScanned = { code ->
                            scope.launch {
                                val product = dao.find(code)
                                if(product == null) message = "این بارکد ثبت نشده است: $code"
                                else {
                                    val current = invoice.toMutableList()
                                    val index = current.indexOfFirst { it.first.barcode == code }
                                    if(index >= 0) current[index] = current[index].first to (current[index].second + 1)
                                    else current.add(product to 1)
                                    invoice = current
                                    message = "اضافه شد: ${product.name}"
                                }
                            }
                        })
                        Text(message)
                        LazyColumn(Modifier.weight(1f, fill = false)) {
                            items(invoice, key = { it.first.barcode }) { line ->
                                Card(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                                    Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(line.first.name)
                                            Text("${line.first.price} تومان × ${line.second}")
                                        }
                                        TextButton(onClick = {
                                            val copy = invoice.toMutableList()
                                            val i = copy.indexOfFirst { it.first.barcode == line.first.barcode }
                                            if (i >= 0) {
                                                if (copy[i].second > 1) copy[i] = copy[i].first to (copy[i].second - 1)
                                                else copy.removeAt(i)
                                                invoice = copy
                                            }
                                        }) { Text("−") }
                                        Text("${line.second}")
                                        TextButton(onClick = {
                                            invoice = invoice.map { if (it.first.barcode == line.first.barcode) it.first to (it.second + 1) else it }
                                        }) { Text("+") }
                                        IconButton(onClick = { invoice = invoice.filterNot { it.first.barcode == line.first.barcode } }) { Icon(Icons.Default.Delete, "حذف") }
                                    }
                                }
                            }
                        }
                        val total = invoice.sumOf { it.first.price * it.second }
                        Text("جمع کل: ${"%,d".format(total)} تومان", style = MaterialTheme.typography.titleLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { invoice = emptyList(); message = "فاکتور جدید آماده است." }, modifier = Modifier.weight(1f)) { Text("فاکتور جدید") }
                            OutlinedButton(onClick = {
                                val line = invoice.indexOfFirst { it.first.barcode == scanned }
                                if(line >= 0) {
                                    val copy = invoice.toMutableList()
                                    if(copy[line].second > 1) copy[line] = copy[line].first to (copy[line].second - 1) else copy.removeAt(line)
                                    invoice = copy
                                }
                            }, modifier = Modifier.weight(1f)) { Text("کم‌کردن تعداد") }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TopAppBarCompat(title: String, onBack: () -> Unit) {
    TopAppBar(title = { Text(title) }, navigationIcon = {
        if(title != "گهر مارکت") IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "بازگشت") }
    })
}

@Composable
fun ScannerView(onScanned: (String) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var granted by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { permission.launch(Manifest.permission.CAMERA) }
    if(!granted) {
        Box(Modifier.fillMaxWidth().height(190.dp), contentAlignment = Alignment.Center) {
            Text("برای اسکن بارکد، اجازه دسترسی دوربین را فعال کن.")
        }
    } else {
        Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                val previewView = PreviewView(ctx).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
                val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                cameraProviderFuture.addListener({
                    val provider = cameraProviderFuture.get()
                    val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                    val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                    val scanner = BarcodeScanning.getClient()
                    val executor = Executors.newSingleThreadExecutor()
                    var lastCode = ""
                    var lastAt = 0L
                    analysis.setAnalyzer(executor) { proxy ->
                        val media = proxy.image
                        if(media == null) { proxy.close(); return@setAnalyzer }
                        val image = InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees)
                        scanner.process(image).addOnSuccessListener { barcodes ->
                            val code = barcodes.firstOrNull()?.rawValue
                            val now = System.currentTimeMillis()
                            if(!code.isNullOrBlank() && (code != lastCode || now - lastAt > 1300)) {
                                lastCode = code; lastAt = now
                                ToneGenerator(AudioManager.STREAM_MUSIC, 90).startTone(ToneGenerator.TONE_PROP_BEEP, 140)
                                ContextCompat.getMainExecutor(ctx).execute { onScanned(code) }
                            }
                        }.addOnCompleteListener { proxy.close() }
                    }
                    try {
                        provider.unbindAll()
                        provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                    } catch (_: Exception) { }
                }, ContextCompat.getMainExecutor(ctx))
                previewView
            }
        )
        Box(
            Modifier.fillMaxWidth(0.78f).height(82.dp)
                .border(2.dp, androidx.compose.ui.graphics.Color(0xFF35D07F), RoundedCornerShape(12.dp))
        )
        }
    }
}
