package com.medicalshop.pos

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Global UI state shared by all screens. */
object App {
    var bn by mutableStateOf(true)
    var rev by mutableIntStateOf(0)
    var msg by mutableStateOf("")
    val cart = mutableStateListOf<CartLine>()
    var customer by mutableStateOf("Walk-in")
    var payment by mutableStateOf("Cash")
    var discount by mutableStateOf("")
    var received by mutableStateOf("")
    fun bump() {
        rev++
    }

    fun toast(m: String) {
        msg = m
    }
}

fun t(en: String, bn: String): String = if (App.bn) bn else en

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val db = PosDb(this)
        App.bn = db.setting("lang", "bn") == "bn"
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Color(0xFF087F8C))) {
                ZaraApp(db)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ZaraApp(db: PosDb) {
    val ctx = LocalContext.current
    var tab by remember { mutableIntStateOf(0) }
    var receipt by remember { mutableStateOf<SaleRec?>(null) }
    val snack = remember { SnackbarHostState() }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 31 &&
            ctx.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            perm.launch(Manifest.permission.BLUETOOTH_CONNECT)
        }
    }
    LaunchedEffect(App.msg) {
        if (App.msg.isNotBlank()) {
            snack.showSnackbar(App.msg)
            App.msg = ""
        }
    }

    val shop = remember(App.rev) { db.setting("shop_name", "ZARA SURGICAL STORE") }
    val titles = listOf(t("Home", "হোম"), t("Sell", "বিক্রয়"), t("Products", "পণ্য"), t("Purchase", "ক্রয়"), t("More", "আরও"))
    val icons = listOf("⌂", "৳", "▦", "＋", "☰")

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(shop, style = MaterialTheme.typography.titleMedium)
                        Text("POS", style = MaterialTheme.typography.labelSmall)
                    }
                },
                actions = {
                    TextButton(onClick = {
                        App.bn = !App.bn
                        db.putSetting("lang", if (App.bn) "bn" else "en")
                    }) { Text(if (App.bn) "English" else "বাংলা") }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                titles.forEachIndexed { i, title ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = { Text(icons[i]) },
                        label = { Text(title, maxLines = 1) }
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(snack) }
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad).padding(horizontal = 12.dp)) {
            when (tab) {
                0 -> HomeScreen(db) { tab = 1 }
                1 -> SellScreen(db) { receipt = it }
                2 -> ProductsScreen(db)
                3 -> PurchaseScreen(db)
                else -> MoreScreen(db) { receipt = it }
            }
        }
    }

    val r = receipt
    if (r != null) ReceiptDialog(db, r) { receipt = null }
}

// ---------------------------------------------------------------- common widgets

@Composable
fun Field(
    label: String, value: String, number: Boolean = false,
    modifier: Modifier = Modifier.fillMaxWidth(), onChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) },
        modifier = modifier, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text)
    )
}

@Composable
fun Metric(label: String, value: Double, modifier: Modifier = Modifier.fillMaxWidth(), negativeRed: Boolean = false) {
    ElevatedCard(modifier) {
        Column(Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.bodySmall)
            Text(
                money(value), style = MaterialTheme.typography.titleLarge,
                color = if (negativeRed && value < 0) MaterialTheme.colorScheme.error else Color.Unspecified
            )
        }
    }
}

@Composable
fun Heading(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(vertical = 4.dp))
}

// ---------------------------------------------------------------- Home

@Composable
fun HomeScreen(db: PosDb, goSell: () -> Unit) {
    val rev = App.rev
    val td = remember(rev) { db.stats(today()) }
    val mo = remember(rev) { db.stats(today().take(7)) }
    val low = remember(rev) { db.products(limit = 100000).filter { it.stock <= it.reorder } }
    val due = remember(rev) { db.totalDue() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Spacer(Modifier.height(4.dp))
        Button(onClick = goSell, modifier = Modifier.fillMaxWidth().height(56.dp)) {
            Text(t("+ New Sale", "+ নতুন বিক্রয়"), fontSize = 18.sp)
        }
        Heading(t("Today", "আজ") + " • " + today())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Metric(t("Sales", "বিক্রয়"), td.sales, Modifier.weight(1f))
            Metric(t("Profit", "লাভ"), td.gross, Modifier.weight(1f))
        }
        Text("${t("Bills today", "আজকের বিল")}: ${td.bills}")
        Heading(t("This month", "এই মাস") + " • " + today().take(7))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Metric(t("Sales", "বিক্রয়"), mo.sales, Modifier.weight(1f))
            Metric(t("Gross profit", "মোট লাভ"), mo.gross, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Metric(t("Expenses", "খরচ"), mo.expenses, Modifier.weight(1f))
            Metric(t("Net profit", "নিট লাভ"), mo.net, Modifier.weight(1f), negativeRed = true)
        }
        Metric(t("Customer dues (receivable)", "কাস্টমারের বাকি"), due)
        Heading(t("Low stock / reorder", "কম স্টক / রিঅর্ডার") + " (${low.size})")
        if (low.isEmpty()) Text(t("All products are above reorder level.", "সব পণ্যের স্টক ঠিক আছে।"))
        low.take(40).forEach {
            Text("• ${it.name} (${it.sku}) — ${t("stock", "স্টক")} ${num(it.stock)} / ${num(it.reorder)}", color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(12.dp))
    }
}

// ---------------------------------------------------------------- Sell

@Composable
fun SellScreen(db: PosDb, onReceipt: (SaleRec) -> Unit) {
    var query by remember { mutableStateOf("") }
    val results = remember(query, App.rev) { if (query.isBlank()) emptyList() else db.products(query, 12) }

    fun addToCart(p: Product) {
        if (p.stock <= 0) {
            App.toast(t("Out of stock", "স্টক নেই") + ": " + p.name); return
        }
        val i = App.cart.indexOfFirst { it.sku == p.sku }
        if (i >= 0) {
            val l = App.cart[i]
            App.cart[i] = l.copy(qty = l.qty + 1)
        } else {
            App.cart.add(CartLine(p.sku, p.name, 1.0, p.price, p.cost, p.stock))
        }
        query = ""
    }

    val subtotal = App.cart.sumOf { it.qty * it.price }
    val disc = App.discount.d()
    val total = (subtotal - disc).coerceAtLeast(0.0)
    val recv = if (App.received.isBlank()) (if (App.payment == "Due") 0.0 else total) else App.received.d()
    val overStock = App.cart.any { it.qty > it.stock + 1e-9 }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Spacer(Modifier.height(4.dp))
        OutlinedTextField(
            value = query, onValueChange = { query = it },
            label = { Text(t("Search / scan SKU or barcode", "নাম / SKU / বারকোড লিখুন বা স্ক্যান করুন")) },
            modifier = Modifier.fillMaxWidth(), singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {
                val exact = db.product(query)
                if (exact != null) addToCart(exact)
                else if (results.size == 1) addToCart(results[0])
                else if (query.isNotBlank()) App.toast(t("Select a product from the list", "তালিকা থেকে পণ্য বেছে নিন"))
            })
        )
        results.forEach { p ->
            ElevatedCard(onClick = { addToCart(p) }, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = MaterialTheme.typography.titleSmall)
                        Text("${p.sku} • ${t("Stock", "স্টক")} ${num(p.stock)}", style = MaterialTheme.typography.bodySmall,
                            color = if (p.stock <= p.reorder) MaterialTheme.colorScheme.error else Color.Unspecified)
                    }
                    Text(money(p.price), style = MaterialTheme.typography.titleSmall)
                }
            }
        }

        HorizontalDivider()
        Heading(t("Cart", "কার্ট") + " (${App.cart.size})")
        if (App.cart.isEmpty()) Text(t("Cart is empty. Search a product above.", "কার্ট খালি। উপরে পণ্য খুঁজুন।"))
        App.cart.forEachIndexed { i, l ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp)) {
                    Text(l.name, style = MaterialTheme.typography.titleSmall)
                    Text("${l.sku} • ${money(l.price)} • ${t("Stock", "স্টক")} ${num(l.stock)}", style = MaterialTheme.typography.bodySmall)
                    if (l.qty > l.stock + 1e-9) {
                        Text(t("Quantity is more than stock!", "স্টকের চেয়ে বেশি পরিমাণ!"), color = MaterialTheme.colorScheme.error)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = {
                            if (l.qty > 1) App.cart[i] = l.copy(qty = l.qty - 1) else App.cart.removeAt(i)
                        }, contentPadding = PaddingValues(0.dp), modifier = Modifier.size(40.dp)) { Text("−") }
                        OutlinedTextField(
                            value = num(l.qty),
                            onValueChange = { v ->
                                val q = v.toDoubleOrNull()
                                if (q != null && q >= 0) {
                                    App.cart[i] = l.copy(qty = q)
                                } else if (v.isEmpty()) {
                                    App.cart[i] = l.copy(qty = 0.0)
                                }
                            },
                            modifier = Modifier.width(84.dp), singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                        )
                        OutlinedButton(onClick = { App.cart[i] = l.copy(qty = l.qty + 1) },
                            contentPadding = PaddingValues(0.dp), modifier = Modifier.size(40.dp)) { Text("+") }
                        Spacer(Modifier.weight(1f))
                        Text(money(l.qty * l.price), style = MaterialTheme.typography.titleSmall)
                        TextButton(onClick = { App.cart.removeAt(i) }) { Text("✕") }
                    }
                }
            }
        }

        HorizontalDivider()
        Field(t("Customer", "ক্রেতা"), App.customer) { App.customer = it }
        Text(t("Payment", "পেমেন্ট"))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Cash", "bKash", "Nagad", "Card", "Due").forEach { m ->
                FilterChip(selected = App.payment == m, onClick = { App.payment = m }, label = { Text(m) })
            }
        }
        Field(t("Discount (৳)", "ডিসকাউন্ট (৳)"), App.discount, number = true) { App.discount = it }
        Field(t("Received (৳) — blank = full amount", "গ্রহণ (৳) — ফাঁকা = পুরো টাকা"), App.received, number = true) { App.received = it }

        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("${t("Subtotal", "সাবটোটাল")}: ${money(subtotal)}")
                if (disc > 0) Text("${t("Discount", "ডিসকাউন্ট")}: -${money(disc)}")
                Text("${t("TOTAL", "মোট")}: ${money(total)}", style = MaterialTheme.typography.headlineSmall)
                if (recv >= total) Text("${t("Change", "ফেরত")}: ${money(recv - total)}")
                else Text("${t("Due", "বাকি")}: ${money(total - recv)}", color = MaterialTheme.colorScheme.error)
            }
        }

        Button(
            onClick = {
                try {
                    val id = db.addSale(App.customer.ifBlank { "Walk-in" }, App.payment, disc, recv, App.cart.toList())
                    val rec = db.sale(id)
                    App.cart.clear(); App.discount = ""; App.received = ""; App.customer = "Walk-in"; App.payment = "Cash"
                    App.bump()
                    if (rec != null) onReceipt(rec)
                } catch (e: Exception) {
                    App.toast(e.message ?: "Sale failed")
                }
            },
            enabled = App.cart.isNotEmpty() && !overStock,
            modifier = Modifier.fillMaxWidth().height(56.dp)
        ) { Text(t("Complete Sale & Receipt", "বিক্রয় সম্পন্ন ও রিসিপ্ট"), fontSize = 18.sp) }
        if (App.cart.isNotEmpty()) {
            TextButton(onClick = { App.cart.clear() }, modifier = Modifier.fillMaxWidth()) { Text(t("Clear cart", "কার্ট খালি করুন")) }
        }
        Spacer(Modifier.height(16.dp))
    }
}

// ---------------------------------------------------------------- Receipt dialog + printing

fun printText(ctx: Context, db: PosDb, text: String) {
    val addr = db.setting("printer_addr")
    if (addr.isBlank()) {
        App.toast(t("Select a printer in More > Settings", "More > Settings থেকে প্রিন্টার নির্বাচন করুন")); return
    }
    val okMsg = t("Sent to printer", "প্রিন্টারে পাঠানো হয়েছে")
    val failMsg = t("Print failed", "প্রিন্ট ব্যর্থ")
    val bytes = EscPos.bytes(text)
    val h = Handler(Looper.getMainLooper())
    Thread {
        val r = try {
            EscPos.send(ctx.applicationContext, addr, bytes)
            okMsg
        } catch (e: Exception) {
            failMsg + ": " + (e.message ?: "")
        }
        h.post { App.toast(r) }
    }.start()
}

fun shareText(ctx: Context, text: String) {
    val i = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    ctx.startActivity(Intent.createChooser(i, null))
}

@Composable
fun ReceiptDialog(db: PosDb, s: SaleRec, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val text = remember(s) { ReceiptFmt.build(db, s) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(s.invoice) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(text, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { printText(ctx, db, text) }) { Text(t("Print", "প্রিন্ট")) }
                    OutlinedButton(onClick = { shareText(ctx, text) }) { Text(t("Share", "শেয়ার")) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(t("Close", "বন্ধ")) } }
    )
}
