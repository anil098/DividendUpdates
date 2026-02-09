package com.example.dividendupdates

import android.Manifest
import android.os.Bundle
import android.os.Build
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Card
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material.pullrefresh.PullRefreshIndicator
import androidx.compose.material.pullrefresh.pullRefresh
import androidx.compose.material.pullrefresh.rememberPullRefreshState
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.dividendupdates.ui.theme.DividendUpdatesTheme
import com.example.dividendupdates.data.CorporateActionEntity
import com.example.dividendupdates.data.LocalStore
import com.example.dividendupdates.data.syncFeeds
import com.example.dividendupdates.data.SymbolLookup
import com.google.firebase.messaging.FirebaseMessaging
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarHost
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.MaterialTheme
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Divider
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.DecimalFormat
import kotlinx.coroutines.withTimeout

class MainActivity : ComponentActivity() {
    private var pendingActionId: String? by mutableStateOf(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestPostNotificationsPermissionIfNeeded()
        FirebaseMessaging.getInstance().subscribeToTopic("corporate_actions")
        handleIntent(intent)
        enableEdgeToEdge()
        setContent {
            DividendUpdatesTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    DividendApp(
                        modifier = Modifier.padding(innerPadding),
                        initialActionId = pendingActionId,
                        onActionHandled = { pendingActionId = null }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent) {
        pendingActionId = intent.getStringExtra("action_id")
    }
}

private fun ComponentActivity.requestPostNotificationsPermissionIfNeeded() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        return
    }
    val permission = Manifest.permission.POST_NOTIFICATIONS
    if (ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED) {
        ActivityCompat.requestPermissions(this, arrayOf(permission), 1001)
    }
}

@Composable
fun DividendApp(
    modifier: Modifier = Modifier,
    initialActionId: String?,
    onActionHandled: () -> Unit
) {
    val navController = rememberNavController()
    val selectedTabState = rememberSaveable { mutableStateOf(0) }
    LaunchedEffect(initialActionId) {
        if (!initialActionId.isNullOrBlank()) {
            val encoded = Uri.encode(initialActionId)
            navController.navigate("detail/$encoded")
            onActionHandled()
        }
    }
    NavHost(navController = navController, startDestination = "dividendList", modifier = modifier) {
        composable("dividendList") {
            CorporateActionsList(
                navController = navController,
                selectedTab = selectedTabState.value,
                onTabChange = { selectedTabState.value = it }
            )
        }
        composable("debug") {
            DebugScreen(navController = navController)
        }
        composable(
            route = "detail/{id}",
            arguments = listOf(navArgument("id") { defaultValue = "" })
        ) { backStackEntry ->
            val id = backStackEntry.arguments?.getString("id") ?: ""
            CorporateActionDetail(actionId = id, navController = navController)
        }
        composable("dividendDetail") {
            // Legacy route (unused). Keep for safety.
        }
    }
}

@OptIn(ExperimentalMaterialApi::class)
@Composable
fun CorporateActionsList(
    navController: NavController,
    selectedTab: Int,
    onTabChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val tabs = listOf("Dividend", "Dividend News", "Bonus", "Split")
    val typeFilter = when (selectedTab) {
        0 -> "DIVIDEND_DETAILED"
        1 -> "DIVIDEND_NEWS"
        2 -> "BONUS"
        3 -> "SPLIT"
        else -> "DIVIDEND_DETAILED"
    }
    val itemsState = remember { mutableStateOf(emptyList<CorporateActionEntity>()) }
    val items = itemsState.value
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var isRefreshing by remember { mutableStateOf(false) }
    val pullRefreshState = rememberPullRefreshState(
        refreshing = isRefreshing,
        onRefresh = {
            scope.launch {
                isRefreshing = true
                try {
                    val inserted = syncFeeds(context)
                    LocalStore.pruneExpiredDividends(context)
                    itemsState.value = LocalStore.loadAll(context).sortedByDescending { it.receivedAt }
                    snackbarHostState.showSnackbar("Sync complete. Added $inserted items.")
                } finally {
                    isRefreshing = false
                }
            }
        }
    )
    LaunchedEffect(Unit) {
        LocalStore.pruneExpiredDividends(context)
        itemsState.value = LocalStore.loadAll(context).sortedByDescending { it.receivedAt }
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                LocalStore.pruneExpiredDividends(context)
                itemsState.value = LocalStore.loadAll(context).sortedByDescending { it.receivedAt }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val filteredItems = when (typeFilter) {
        "DIVIDEND_DETAILED" -> items
            .filter { item ->
                if (item.type != "DIVIDEND") return@filter false
                val hasDetails = item.exDate.isNotBlank() ||
                    item.recordDate.isNotBlank() ||
                    item.dividendPerShare.isNotBlank()
                val isDetailed = item.dividendCategory == "DIVIDEND_DETAILED" || item.dividendCategory.isBlank()
                hasDetails && isDetailed
            }
            .sortedWith(
                compareBy(
                    { LocalStore.parseExDateMillis(it.exDate) ?: LocalStore.parseExDateMillis(it.recordDate) ?: Long.MAX_VALUE },
                    { it.receivedAt }
                )
            )
        "DIVIDEND_NEWS" -> items.filter { it.type == "DIVIDEND" && it.dividendCategory == "DIVIDEND_NEWS" }
        else -> items.filter { it.type == typeFilter }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFFF6F7FB), Color(0xFFFFFFFF))
                )
            )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            color = Color.White,
            shape = RoundedCornerShape(20.dp),
            tonalElevation = 2.dp,
            shadowElevation = 6.dp
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Dividend Updates",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        IconButton(onClick = { /* no-op */ }) {
                            Icon(Icons.Filled.Notifications, contentDescription = "Notifications")
                        }
                        IconButton(onClick = { navController.navigate("debug") }) {
                            Icon(Icons.Filled.FilterAlt, contentDescription = "Debug")
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFFF0F2F7))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Search, contentDescription = "Search", tint = Color(0xFF6B7280))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = "Pull to sync latest announcements", color = Color(0xFF6B7280))
                }
            }
        }
        TabRow(selectedTabIndex = selectedTab) {
            tabs.forEachIndexed { index, title ->
                Tab(
                    selected = selectedTab == index,
                    onClick = { onTabChange(index) },
                    text = { Text(title) }
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pullRefresh(pullRefreshState)
        ) {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                if (filteredItems.isEmpty()) {
                    item {
                        Card(
                            modifier = Modifier
                                .padding(16.dp)
                                .fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(text = "Pull to sync corporate actions.")
                                Text(text = "Or wait for notifications.")
                            }
                        }
                    }
                } else {
                itemsIndexed(filteredItems) { index, action ->
                    CorporateActionRow(action, navController, isFirst = index == 0)
                }
                }
            }
            PullRefreshIndicator(
                refreshing = isRefreshing,
                state = pullRefreshState,
                modifier = Modifier.align(androidx.compose.ui.Alignment.TopCenter)
            )
        }
        SnackbarHost(hostState = snackbarHostState, modifier = Modifier.padding(8.dp))
    }
}

@Composable
fun CorporateActionRow(
    action: CorporateActionEntity,
    navController: NavController,
    isFirst: Boolean
) {
    Card(
        modifier = Modifier
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .fillMaxWidth()
            .clickable {
                val encoded = Uri.encode(action.id)
                navController.navigate("detail/$encoded")
            },
        shape = RoundedCornerShape(20.dp),
        elevation = androidx.compose.material3.CardDefaults.cardElevation(defaultElevation = 6.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = action.title, fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Star, contentDescription = "Rating", tint = Color(0xFFF59E0B))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(text = "4.${(action.title.length % 10)}")
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(text = action.source, color = Color(0xFF6B7280))
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(text = action.type)
                if (action.type == "DIVIDEND" && action.dividendCategory.isNotBlank()) {
                    Chip(text = action.dividendCategory.replace("_", " "))
                }
            }
            if (isFirst) {
                val highlight = action.exDate.ifBlank { action.recordDate.ifBlank { action.publishedAtText } }
                if (highlight.isNotBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = if (action.exDate.isNotBlank()) "Ex-Date: $highlight" else "Record Date: $highlight",
                        color = Color(0xFF6D5BFF),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            if (action.type == "DIVIDEND" && action.dividendPerShare.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(text = "Dividend: ${action.dividendPerShare}")
            }
            if (action.publishedAtText.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(text = "Published: ${action.publishedAtText}", color = Color(0xFF6B7280))
            }
        }
    }
}

@Composable
fun CorporateActionDetail(actionId: String, navController: NavController) {
    val context = LocalContext.current
    var action by remember { mutableStateOf<CorporateActionEntity?>(null) }
    val scope = rememberCoroutineScope()
    var symbolInput by remember { mutableStateOf("") }
    var quote by remember { mutableStateOf<StockQuote?>(null) }
    var priceLoading by remember { mutableStateOf(false) }
    var priceError by remember { mutableStateOf("") }
    var manualPriceInput by remember { mutableStateOf("") }
    LaunchedEffect(actionId) {
        val decoded = Uri.decode(actionId)
        action = LocalStore.getById(context, decoded)
    }
    LaunchedEffect(action?.title) {
        if (symbolInput.isBlank()) {
            val company = action?.title?.let { extractCompanyName(it) }.orEmpty()
            if (company.isNotBlank()) {
                val symbol = SymbolLookup.findSymbol(context, company) ?: searchSymbol(company)
                if (!symbol.isNullOrBlank()) {
                    symbolInput = symbol
                    priceLoading = true
                    priceError = ""
                    try {
                        quote = fetchStockQuote(symbolInput.trim())
                        if (quote?.error != null) {
                            priceError = quote?.error ?: "Price fetch failed"
                        }
                    } finally {
                        priceLoading = false
                    }
                } else {
                    priceError = "Symbol not found for $company"
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF6F7FB))
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = Color.White,
            shadowElevation = 4.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = { navController.popBackStack() }) {
                    Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                }
                Text(text = "Details", fontWeight = FontWeight.SemiBold)
                IconButton(onClick = { /* no-op */ }) {
                    Icon(Icons.Filled.Notifications, contentDescription = "Alerts")
                }
            }
        }

        Card(
            modifier = Modifier
                .padding(16.dp)
                .fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            elevation = androidx.compose.material3.CardDefaults.cardElevation(defaultElevation = 8.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                val current = action
                if (current == null) {
                    Text(text = "Details not found.")
                } else {
                    Text(text = current.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(text = current.source, color = Color(0xFF6B7280))
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip(text = current.type)
                        if (current.type == "DIVIDEND" && current.dividendCategory.isNotBlank()) {
                            Chip(text = current.dividendCategory.replace("_", " "))
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    if (current.exDate.isNotBlank()) {
                        Text(text = "Ex-Date: ${current.exDate}", color = Color(0xFF6D5BFF), fontWeight = FontWeight.SemiBold)
                    }
                    if (current.recordDate.isNotBlank()) {
                        Text(text = "Record Date: ${current.recordDate}")
                    }
                    if (current.dividendPerShare.isNotBlank()) {
                        Text(text = "Dividend: ${current.dividendPerShare}")
                    }
                    if (current.faceValue.isNotBlank()) {
                        Text(text = "Face Value: ${current.faceValue}")
                    }
                    if (current.publishedAtText.isNotBlank()) {
                        Text(text = "Published: ${current.publishedAtText}")
                    }
                    if (current.description.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Divider()
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(text = current.description)
                    }
                    if (current.link.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Open Link",
                            modifier = Modifier
                                .padding(top = 8.dp)
                                .clickable {
                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(current.link))
                                    context.startActivity(intent)
                                }
                        )
                    }
                }
            }
        }

        if (action?.type == "DIVIDEND") {
            Card(
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                elevation = androidx.compose.material3.CardDefaults.cardElevation(defaultElevation = 8.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(text = "Investment Calculator (₹1,00,000)", fontWeight = FontWeight.SemiBold)
                    Spacer(modifier = Modifier.height(8.dp))
                    if (symbolInput.isNotBlank()) {
                        Text(text = "Symbol: $symbolInput")
                    } else {
                        Text(text = "Symbol: Not found")
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                scope.launch {
                                    priceLoading = true
                                    priceError = ""
                                    try {
                                        if (symbolInput.isNotBlank()) {
                                            quote = fetchStockQuote(symbolInput.trim())
                                            if (quote?.error != null) {
                                                priceError = quote?.error ?: "Price fetch failed"
                                            }
                                        } else {
                                            priceError = "Symbol not found"
                                        }
                                    } finally {
                                        priceLoading = false
                                    }
                                }
                            }
                        ) {
                            Text(text = if (priceLoading) "Loading..." else "Refresh Price")
                        }
                    }
                    if (priceError.isNotBlank()) {
                        Text(text = priceError, color = MaterialTheme.colorScheme.error)
                    }
                    val price = quote?.lastPrice
                    if (price != null) {
                        val shares = (100000.0 / price).toInt()
                        val dividendPerShare = parseDividendAmount(action?.dividendPerShare ?: "")
                        Text(text = "Last Price: ₹${formatNumber(price)}")
                        Text(text = "Shares for ₹1,00,000: $shares")
                        if (dividendPerShare != null) {
                            val totalDividend = shares * dividendPerShare
                            Text(text = "Dividend per share: ₹${formatNumber(dividendPerShare)}")
                            Text(text = "Estimated dividend: ₹${formatNumber(totalDividend)}")
                        } else {
                            Text(text = "Dividend per share not available")
                        }
                        Text(
                            text = "Price source: third-party API (may be delayed)",
                            style = MaterialTheme.typography.bodySmall
                        )
                    } else {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(text = "Enter price manually")
                        OutlinedTextField(
                            value = manualPriceInput,
                            onValueChange = { manualPriceInput = it },
                            placeholder = { Text("e.g., 2450.50") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        val manualPrice = manualPriceInput.toDoubleOrNull()
                        if (manualPrice != null && manualPrice > 0) {
                            val shares = (100000.0 / manualPrice).toInt()
                            val dividendPerShare = parseDividendAmount(action?.dividendPerShare ?: "")
                            Text(text = "Manual Price: ₹${formatNumber(manualPrice)}")
                            Text(text = "Shares for ₹1,00,000: $shares")
                            if (dividendPerShare != null) {
                                val totalDividend = shares * dividendPerShare
                                Text(text = "Dividend per share: ₹${formatNumber(dividendPerShare)}")
                                Text(text = "Estimated dividend: ₹${formatNumber(totalDividend)}")
                            } else {
                                Text(text = "Dividend per share not available")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Chip(text: String) {
    Box(
        modifier = Modifier
            .background(Color(0xFFEDEBFF), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(text = text, color = Color(0xFF5B4BDB), fontWeight = FontWeight.SemiBold)
    }
}

data class StockQuote(
    val symbol: String,
    val lastPrice: Double?,
    val error: String? = null
)

private suspend fun fetchStockQuote(symbol: String): StockQuote {
    if (symbol.isBlank()) return StockQuote(symbol, null, "Symbol is required")
    val candidates = buildList {
        add(symbol)
        if (symbol.endsWith(".NS") || symbol.endsWith(".BO")) {
            add(symbol.substringBeforeLast("."))
        } else {
            add("$symbol.NS")
            add("$symbol.BO")
        }
    }.distinct()

    for (sym in candidates) {
        val url = "https://military-jobye-haiqstudios-14f59639.koyeb.app/stock?symbol=${Uri.encode(sym)}&res=num"
        val (code, body) = withTimeout(15000) { httpGet(url) }
        if (code != 200) {
            continue
        }
        try {
            val json = JSONObject(body)
            val status = json.optString("status")
            if (status != "success") {
                continue
            }
            val data = json.optJSONObject("data")
            val lastPrice = data?.optDouble("last_price")
            if (lastPrice != null && lastPrice > 0.0) {
                return StockQuote(sym, lastPrice)
            }
        } catch (_: Exception) {
            continue
        }
    }

    return StockQuote(symbol, null, "Failed to fetch price (API not reachable or symbol invalid)")
}

private suspend fun searchSymbol(company: String): String? {
    if (company.isBlank()) return null
    val url = "https://military-jobye-haiqstudios-14f59639.koyeb.app/search?q=${Uri.encode(company)}"
    return try {
        val (code, body) = withTimeout(15000) { httpGet(url) }
        if (code != 200) return null
        val json = JSONObject(body)
        val results = json.optJSONArray("results") ?: return null
        if (results.length() == 0) return null
        val first = results.getJSONObject(0)
        val symbol = first.optString("symbol")
        if (symbol.isBlank()) null else "$symbol.NS"
    } catch (_: Exception) {
        null
    }
}

private suspend fun httpGet(urlStr: String): Pair<Int, String> {
    return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val url = URL(urlStr)
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 15000
            setRequestProperty("Accept", "application/json")
            setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
            )
        }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
        code to body
    }
}

private fun parseDividendAmount(text: String): Double? {
    val regex = Regex("(?i)rs\\.?\\s*([0-9]+(?:\\.[0-9]+)?)")
    val match = regex.find(text)
    return match?.groupValues?.getOrNull(1)?.toDoubleOrNull()
}

private fun formatNumber(value: Double): String {
    val df = DecimalFormat("#,##0.00")
    return df.format(value)
}

private fun extractCompanyName(title: String): String {
    val parts = title.split("-", "–", ":")
    return parts.firstOrNull()?.trim().orEmpty()
}

@Composable
fun DebugScreen(navController: NavController) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var token by remember { mutableStateOf("Loading...") }
    var topicStatus by remember { mutableStateOf("Subscribing...") }
    val context = LocalContext.current

    DisposableEffect(Unit) {
        FirebaseMessaging.getInstance().token
            .addOnCompleteListener { task ->
                token = if (task.isSuccessful) task.result else "Token fetch failed"
            }
        FirebaseMessaging.getInstance()
            .subscribeToTopic("corporate_actions")
            .addOnCompleteListener { task ->
                topicStatus = if (task.isSuccessful) "Subscribed" else "Subscribe failed"
            }
        onDispose { }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = "Debug")
            Text(
                text = "Back",
                modifier = Modifier.clickable { navController.popBackStack() }
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(text = "Topic Status: $topicStatus")
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                modifier = Modifier.weight(1f),
                onClick = {
                    topicStatus = "Subscribing..."
                    FirebaseMessaging.getInstance()
                        .subscribeToTopic("corporate_actions")
                        .addOnCompleteListener { task ->
                            topicStatus = if (task.isSuccessful) "Subscribed" else "Subscribe failed"
                        }
                }
            ) {
                Text(text = "Resubscribe")
            }
            Button(
                modifier = Modifier.weight(1f),
                onClick = {
                    val intent = Intent(
                        Settings.ACTION_APP_NOTIFICATION_SETTINGS
                    ).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    context.startActivity(intent)
                }
            ) {
                Text(text = "Notification Settings")
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(text = "FCM Token:")
        Text(text = token)
        Spacer(modifier = Modifier.height(8.dp))
        Button(
            modifier = Modifier.wrapContentWidth(),
            onClick = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                val clip = ClipData.newPlainText("FCM Token", token)
                clipboard.setPrimaryClip(clip)
                scope.launch { snackbarHostState.showSnackbar("Token copied") }
            }
        ) {
            Text(text = "Copy Token")
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(text = "Test notifications are sent by GitHub Actions.")
        Text(text = "Use workflow_dispatch in GitHub to trigger.")
        SnackbarHost(hostState = snackbarHostState, modifier = Modifier.padding(top = 16.dp))
    }
}

@Preview(showBackground = true)
@Composable
fun DividendListPreview() {
    DividendUpdatesTheme {
        val navController = rememberNavController()
        CorporateActionsList(
            navController = navController,
            selectedTab = 0,
            onTabChange = {}
        )
    }
}
