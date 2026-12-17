package com.nexusweather.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.animation.core.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.geometry.Offset
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.coroutines.delay
import java.time.format.DateTimeFormatter
import java.util.Locale

private val Night = Color(0xFF000000)
private val Panel = Color(0xFF171717)
private val Cyan = Color(0xFFB7C7D8)
private val Muted = Color(0xFF9A9A9A)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.BLACK
        window.navigationBarColor = android.graphics.Color.BLACK
        if (android.os.Build.VERSION.SDK_INT >= 29) { window.isNavigationBarContrastEnforced = false; window.isStatusBarContrastEnforced = false }
        setContent { NexusApp() }
    }
}

data class Place(val name: String, val country: String, val lat: Double, val lon: Double)
data class Weather(val place: Place, val temp: Int, val feels: Int, val code: Int, val humidity: Int, val wind: Int, val pressure: Int, val uv: Double, val hourlyTimes: List<String>, val hourlyTemps: List<Int>, val hourlyCodes: List<Int>, val dailyDates: List<String>, val highs: List<Int>, val lows: List<Int>, val dailyCodes: List<Int>, val rain: List<Int>)

private suspend fun getJson(url: String): JSONObject = withContext(Dispatchers.IO) {
    val c = (URL(url).openConnection() as HttpURLConnection).apply { connectTimeout = 12000; readTimeout = 12000; requestMethod = "GET" }
    try { JSONObject(c.inputStream.bufferedReader().use { it.readText() }) } finally { c.disconnect() }
}

private suspend fun searchPlace(query: String): Place {
    val q = URLEncoder.encode(query, "UTF-8")
    val root = getJson("https://geocoding-api.open-meteo.com/v1/search?name=$q&count=1&language=ru&format=json")
    val r = root.optJSONArray("results")?.optJSONObject(0) ?: error("Город не найден")
    return Place(r.optString("name"), r.optString("country"), r.getDouble("latitude"), r.getDouble("longitude"))
}

private suspend fun loadWeather(place: Place): Weather {
    val url = "https://api.open-meteo.com/v1/forecast?latitude=${place.lat}&longitude=${place.lon}" +
        "&current=temperature_2m,relative_humidity_2m,apparent_temperature,is_day,weather_code,pressure_msl,wind_speed_10m" +
        "&hourly=temperature_2m,precipitation_probability,weather_code" +
        "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,uv_index_max" +
        "&timezone=auto&forecast_days=7"
    val j = getJson(url); val cur = j.getJSONObject("current"); val h = j.getJSONObject("hourly"); val d = j.getJSONObject("daily")
    fun ints(o: JSONObject, key: String) = (0 until o.getJSONArray(key).length()).map { o.getJSONArray(key).optDouble(it).toInt() }
    val times = h.getJSONArray("time")
    val now = LocalDateTime.now()
    val start = (0 until times.length()).firstOrNull { runCatching { LocalDateTime.parse(times.getString(it)).hour >= now.hour }.getOrDefault(false) } ?: 0
    val ht = (start until minOf(start + 24, times.length())).map { times.getString(it).takeLast(5) }
    val temps = ints(h,"temperature_2m").drop(start).take(24)
    val codes = ints(h,"weather_code").drop(start).take(24)
    val dates = d.getJSONArray("time")
    return Weather(place, cur.getDouble("temperature_2m").toInt(), cur.getDouble("apparent_temperature").toInt(), cur.getInt("weather_code"), cur.getInt("relative_humidity_2m"), cur.getDouble("wind_speed_10m").toInt(), cur.getDouble("pressure_msl").toInt(), d.getJSONArray("uv_index_max").optDouble(0), ht, temps, codes,
        (0 until dates.length()).map { dates.getString(it) }, ints(d,"temperature_2m_max"), ints(d,"temperature_2m_min"), ints(d,"weather_code"), ints(d,"precipitation_probability_max"))
}

private fun condition(code: Int): String = when(code) {
    0 -> "Ясное небо"; 1 -> "Преимущественно ясно"; 2 -> "Переменная облачность"; 3 -> "Пасмурно"
    45,48 -> "Туман"; in 51..57 -> "Морось"; in 61..67 -> "Дождь"; in 71..77 -> "Снег"
    in 80..82 -> "Ливень"; in 85..86 -> "Снегопад"; in 95..99 -> "Гроза"; else -> "Переменная погода"
}
private fun weatherIcon(code: Int): String = when(code) { 0,1 -> "☀"; 2,3 -> "☁"; 45,48 -> "☁"; in 51..67, in 80..82 -> "🌧"; in 71..77,85,86 -> "❄"; in 95..99 -> "⚡"; else -> "☁" }
private fun dayName(s: String): String = runCatching { LocalDate.parse(s).format(DateTimeFormatter.ofPattern("EEE", Locale("ru"))).replaceFirstChar { it.uppercase() } }.getOrDefault(s)

@Composable fun NexusApp() {
    var place by remember { mutableStateOf(Place("Казань", "Россия", 55.7961, 49.1064)) }
    var weather by remember { mutableStateOf<Weather?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var searchOpen by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var clockNow by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(Unit) { while (true) { clockNow = LocalTime.now(); delay(15_000) } }
    val scope = rememberCoroutineScope()
    fun refresh(p: Place) { loading = true; error = ""; scope.launch { try { weather = loadWeather(p); place = p } catch (e: Exception) { error = e.message ?: "Не удалось загрузить погоду" }; loading = false } }
    LaunchedEffect(Unit) { refresh(place) }
    MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFFD7E0EA), background = Color.Black, surface = Color(0xFF171717))) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            Column(Modifier.fillMaxSize()) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
                    Spacer(Modifier.height(12.dp))
                    // One UI inspired black lock-screen clock with iOS-style oversized numerals.
                    Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(clockNow.format(DateTimeFormatter.ofPattern("HH:mm")), color = Color(0xFFF5F5F7), fontSize = 76.sp, fontWeight = FontWeight.ExtraLight, letterSpacing = (-4).sp, lineHeight = 78.sp)
                        Text(LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale("ru"))).replaceFirstChar { it.uppercase() }, color = Color(0xFF9A9A9A), fontSize = 14.sp, letterSpacing = .2.sp)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column { Text("NEXUS WEATHER", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp); Text("SAMSUNG ONE UI • DARK EDITION", color = Color(0xFF9AA6B2), fontSize = 8.sp, letterSpacing = 1.2.sp) }
                        Row { IconButton(onClick = { searchOpen = !searchOpen }) { Icon(Icons.Default.Search, null, tint = Color.White) }; IconButton(onClick = { refresh(place) }) { Icon(Icons.Default.Refresh, null, tint = Color(0xFFB9C8D8)) } }
                    }
                    if(searchOpen) { Row(verticalAlignment = Alignment.CenterVertically) { OutlinedTextField(value=query,onValueChange={query=it},modifier=Modifier.weight(1f),singleLine=true,placeholder={Text("Найти город")}); IconButton(onClick={ if(query.isNotBlank()) scope.launch { loading=true; try { val p=searchPlace(query); refresh(p); searchOpen=false; query="" } catch(e:Exception){error=e.message ?: "Город не найден";loading=false} } }) { Icon(Icons.Default.ArrowForward,null,tint=Color(0xFFB9C8D8)) } } }
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment=Alignment.CenterVertically) { Icon(Icons.Default.Public, null, tint=Color(0xFFB9C8D8), modifier=Modifier.size(15.dp)); Spacer(Modifier.width(7.dp)); Text("${place.name.uppercase()}, ${place.country.uppercase()}", color=Color.White, fontSize=11.sp, letterSpacing=1.2.sp); Spacer(Modifier.weight(1f)); Text("● LIVE DATA", color=Color(0xFFB5D8C4), fontSize=9.sp) }
                    if(selectedTab==0) {
                        Spacer(Modifier.height(12.dp))
                        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Brush.linearGradient(listOf(Color(0xFF20242A),Color(0xFF171A1F),Color(0xFF111316)))).border(1.dp,Color(0x447D8998),RoundedCornerShape(28.dp)).padding(18.dp)) {
                            Column {
                                Text("ПОГОДА СЕЙЧАС", color=Color(0xFFB9C8D8), fontSize=9.sp, letterSpacing=2.sp)
                                Row(verticalAlignment=Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("${weather?.temp?.let { "$it°" } ?: "--°"}", color=Color.White, fontSize=68.sp, fontWeight=FontWeight.ExtraLight)
                                        Text(weather?.let { condition(it.code) } ?: if(loading) "Синхронизация…" else "Нет данных", color=Color.White, fontSize=15.sp)
                                        Text("Ощущается ${weather?.feels?.let { "$it°" } ?: "—"}", color=Color(0xFF9CB7D4), fontSize=11.sp)
                                    }
                                    OrbitalWeather(weather?.code ?: 2)
                                }
                                HorizontalDivider(color=Color(0x335B8DB8)); Spacer(Modifier.height(14.dp))
                                Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.SpaceBetween) { Metric("ВЛАЖНОСТЬ","${weather?.humidity ?: 0}%","💧"); Metric("ВЕТЕР","${weather?.wind ?: 0} км/ч","◈"); Metric("ДАВЛЕНИЕ","${weather?.pressure ?: 0}","⌁") }
                            }
                        }
                        Spacer(Modifier.height(22.dp)); SectionTitle("ПО ЧАСАМ", "24 ЧАСА")
                        Spacer(Modifier.height(10.dp)); weather?.let { w -> LazyRow(horizontalArrangement=Arrangement.spacedBy(9.dp)) { items(w.hourlyTimes.indices.toList()) { i -> Column(Modifier.width(65.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFF17191D)).border(1.dp,Color(0x224B8AB8),RoundedCornerShape(16.dp)).padding(vertical=12.dp),horizontalAlignment=Alignment.CenterHorizontally) { Text(if(i==0) "NOW" else w.hourlyTimes[i],color=Color(0xFF9CB7D4),fontSize=9.sp); Text(weatherIcon(w.hourlyCodes.getOrElse(i){0}),fontSize=21.sp); Text("${w.hourlyTemps.getOrElse(i){0}}°",color=Color.White,fontSize=16.sp,fontWeight=FontWeight.Bold) } } } }
                        Spacer(Modifier.height(22.dp)); SectionTitle("НА НЕДЕЛЮ", "7 ДНЕЙ")
                        Spacer(Modifier.height(10.dp)); weather?.let { w -> Column(Modifier.clip(RoundedCornerShape(20.dp)).background(Color(0xFF17191D)).padding(horizontal=14.dp)) { w.dailyDates.indices.forEach { i -> Row(Modifier.fillMaxWidth().padding(vertical=11.dp),verticalAlignment=Alignment.CenterVertically) { Text(if(i==0) "Сегодня" else dayName(w.dailyDates[i]),color=Color.White,modifier=Modifier.width(78.dp)); Text(weatherIcon(w.dailyCodes[i]),fontSize=19.sp,modifier=Modifier.width(38.dp)); Text("${w.rain.getOrElse(i){0}}%",color=Color(0xFFB9C8D8),fontSize=11.sp); Spacer(Modifier.weight(1f)); Text("${w.lows[i]}°",color=Color(0xFF91A8C3)); Spacer(Modifier.width(16.dp)); Text("${w.highs[i]}°",color=Color.White,fontWeight=FontWeight.Bold) }; if(i!=w.dailyDates.lastIndex) HorizontalDivider(color=Color(0x223B6085)) } } }
                    } else {
                        Spacer(Modifier.height(18.dp)); Text("РАДАР ОСАДКОВ",color=Color.White,fontSize=17.sp,fontWeight=FontWeight.Bold,letterSpacing=1.sp)
                        Text("КАРТА ПОГОДЫ • СЛОЙ ОСАДКОВ",color=Color(0xFFB9C8D8),fontSize=9.sp,letterSpacing=1.3.sp)
                        Spacer(Modifier.height(12.dp)); RadarMap(place.lat,place.lon)
                        Spacer(Modifier.height(12.dp)); Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) { listOf("Дождь","Снег","Осадки").forEach { label -> Surface(color=Color(0xFF202328),shape=RoundedCornerShape(12.dp)) { Text(label,color=Color(0xFFB9D9F1),fontSize=11.sp,modifier=Modifier.padding(horizontal=12.dp,vertical=9.dp)) } } }
                        Spacer(Modifier.height(14.dp)); Text("Радар отображает слой осадков RainViewer поверх карты. Доступность и задержка зависят от поставщика данных.",color=Color(0xFF8FA8C3),fontSize=11.sp,lineHeight=17.sp)
                    }
                    if(error.isNotBlank()) { Spacer(Modifier.height(12.dp)); Text(error,color=Color(0xFFFF9292),fontSize=12.sp) }
                    Spacer(Modifier.height(20.dp)); Text("DATA: OPEN-METEO  •  RADAR: RAINVIEWER",color=Color(0xFF718BA8),fontSize=8.sp,letterSpacing=1.sp,modifier=Modifier.fillMaxWidth(),textAlign=TextAlign.Center); Spacer(Modifier.height(12.dp))
                }
                NavigationBar(containerColor=Color(0xFF090909),contentColor=Color(0xFFB9C8D8)) {
                    NavigationBarItem(selected=selectedTab==0,onClick={selectedTab=0},icon={Icon(Icons.Default.Public,null)},label={Text("Погода",fontSize=10.sp)},colors=NavigationBarItemDefaults.colors(selectedIconColor=Color(0xFFB9C8D8),selectedTextColor=Color(0xFFB9C8D8),indicatorColor=Color(0xFF30363D),unselectedIconColor=Color(0xFF777F89),unselectedTextColor=Color(0xFF777F89)))
                    NavigationBarItem(selected=selectedTab==1,onClick={selectedTab=1},icon={Icon(Icons.Default.WaterDrop,null)},label={Text("Радар",fontSize=10.sp)},colors=NavigationBarItemDefaults.colors(selectedIconColor=Color(0xFFB9C8D8),selectedTextColor=Color(0xFFB9C8D8),indicatorColor=Color(0xFF30363D),unselectedIconColor=Color(0xFF777F89),unselectedTextColor=Color(0xFF777F89)))
                }
            }
        }
    }
}

@Composable private fun OrbitalWeather(code:Int) {
    val transition= rememberInfiniteTransition(label="orbit")
    val angle by transition.animateFloat(initialValue=0f,targetValue=360f,animationSpec=infiniteRepeatable(tween(12000,easing=LinearEasing)),label="rotation")
    val pulse by transition.animateFloat(initialValue=.92f,targetValue=1.06f,animationSpec=infiniteRepeatable(tween(2200,easing=FastOutSlowInEasing),RepeatMode.Reverse),label="pulse")
    Canvas(Modifier.size(142.dp)) {
        val c=Offset(size.width/2,size.height/2); val r=size.minDimension*.29f
        drawCircle(Brush.radialGradient(listOf(Color(0xFFB6EEFF),Color(0xFF3195D0),Color(0xFF123D70)),center=c,radius=r*1.8f),radius=r*pulse,center=c)
        for(i in 0..2) { val rr=r*(1.45f+i*.32f); drawCircle(Color(0x447D8998),radius=rr,center=c,style=Stroke(width=1.1.dp.toPx())) }
        val a=Math.toRadians(angle.toDouble()); val dot=Offset(c.x+cos(a).toFloat()*r*1.77f,c.y+sin(a).toFloat()*r*1.77f); drawCircle(Color(0xFFE2E8EF),radius=4.dp.toPx(),center=dot)
        drawCircle(Color(0x3379D9FF),radius=r*1.1f,center=c,style=Stroke(width=8.dp.toPx()))
    }
}

@Composable private fun RadarMap(lat:Double,lon:Double) {
    val context= androidx.compose.ui.platform.LocalContext.current
    val html= remember(lat,lon) { """<!doctype html><html><head><meta name='viewport' content='width=device-width,initial-scale=1,maximum-scale=1'><link rel='stylesheet' href='https://unpkg.com/leaflet@1.9.4/dist/leaflet.css'/><style>html,body,#map{height:100%;margin:0;background:#071426}.leaflet-control-attribution{font-size:8px!important}</style><script src='https://unpkg.com/leaflet@1.9.4/dist/leaflet.js'></script></head><body><div id='map'></div><script>const map=L.map('map',{zoomControl:false}).setView([$lat,$lon],7);L.tileLayer('https://{s}.basemaps.cartocdn.com/dark_all/{z}/{x}/{y}{r}.png',{attribution:'© OpenStreetMap © CARTO'}).addTo(map);L.circleMarker([$lat,$lon],{radius:7,color:'#7be3ff',fillColor:'#7be3ff',fillOpacity:1}).addTo(map).bindPopup('Выбранный город');fetch('https://api.rainviewer.com/public/weather-maps.json').then(r=>r.json()).then(d=>{let h=d.radar.past[d.radar.past.length-1];L.tileLayer(d.host+h.path+'/256/{z}/{x}/{y}/2/1_1.png',{opacity:.68}).addTo(map)}).catch(()=>{});</script></body></html>""" }
    AndroidView(factory={ ctx -> android.webkit.WebView(ctx).apply { settings.javaScriptEnabled=true; settings.domStorageEnabled=true; settings.loadsImagesAutomatically=true; webViewClient=android.webkit.WebViewClient(); loadDataWithBaseURL("https://localhost/",html,"text/html","UTF-8",null) } },modifier=Modifier.fillMaxWidth().height(390.dp).clip(RoundedCornerShape(22.dp)))
}

@Composable private fun SectionTitle(title: String, subtitle: String) { Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) { Text(title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp); Text(subtitle, color = Muted, fontSize = 9.sp, letterSpacing = 1.sp) } }
@Composable private fun Metric(label: String, value: String, icon: String) { Column { Text(label, color = Muted, fontSize = 8.sp, letterSpacing = 1.sp); Spacer(Modifier.height(5.dp)); Row(verticalAlignment = Alignment.CenterVertically) { Text(icon, color = Cyan, fontSize = 14.sp); Spacer(Modifier.width(5.dp)); Text(value, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) } } }
@Composable private fun SmallMetric(label: String, value: String, symbol: String) {
    Column(
        Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Panel)
            .border(1.dp, Color(0x223F5E80), RoundedCornerShape(18.dp))
            .padding(13.dp)
    ) {
        Text(symbol, color = Cyan, fontSize = 22.sp)
        Spacer(Modifier.height(10.dp))
        Text(value, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Text(label, color = Muted, fontSize = 8.sp, letterSpacing = 1.sp)
    }
}
