package com.mindmatrix.blood

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.firebase.FirebaseException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import com.google.firebase.auth.ktx.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ktx.firestore
import com.google.firebase.ktx.Firebase
import com.google.maps.android.compose.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit
import kotlin.math.*

// ============================================================
// DATA MODELS
// ============================================================

object FB {
    val auth: FirebaseAuth get() = Firebase.auth
    val db: FirebaseFirestore get() = Firebase.firestore
    val uid: String? get() = auth.currentUser?.uid
}

data class User(
    val uid: String = "",
    val name: String = "",
    val phone: String = "",
    val bloodGroup: String = "",
    val lat: Double = 0.0,
    val lng: Double = 0.0,
    val area: String = "",
    val available: Boolean = true,
    val donations: Int = 0
)

data class BloodRequest(
    val id: String = "",
    val uid: String = "",
    val posterName: String = "",
    val posterPhone: String = "",
    val hospital: String = "",
    val address: String = "",
    val lat: Double = 0.0,
    val lng: Double = 0.0,
    val bloodGroup: String = "",
    val units: Int = 1,
    val urgency: String = "HIGH",
    val open: Boolean = true,
    val createdAt: Long = 0L,
    val notes: String = ""
)

data class Acceptance(
    val id: String = "",
    val requestId: String = "",
    val donorId: String = "",
    val donorName: String = "",
    val donorPhone: String = "",
    val donorBloodGroup: String = "",
    val acceptedAt: Long = System.currentTimeMillis()
)

fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    if (lat1 == 0.0 || lat2 == 0.0) return 999.0
    val r = 6371.0
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
    return r * 2 * atan2(sqrt(a), sqrt(1 - a))
}

fun fmtDist(km: Double) = when {
    km > 500 -> "Far"
    km < 1 -> "${(km * 1000).toInt()}m"
    else -> "${"%.1f".format(km)}km"
}

val BloodGroups = listOf("A+", "A-", "B+", "B-", "AB+", "AB-", "O+", "O-")

val BangaloreHospitals = listOf(
    "Manipal Hospital, Old Airport Rd" to LatLng(12.9592, 77.6444),
    "Apollo Hospital, Bannerghatta" to LatLng(12.8950, 77.5979),
    "St. John's Medical College" to LatLng(12.9341, 77.6127),
    "Narayana Health City" to LatLng(12.8123, 77.6945),
    "Fortis Hospital, Cunningham Rd" to LatLng(12.9880, 77.5937),
    "Aster CMI, Sahakar Nagar" to LatLng(13.0519, 77.5929),
    "Sakra World Hospital" to LatLng(12.9234, 77.6853),
    "Victoria Hospital" to LatLng(12.9634, 77.5750),
    "NIMHANS" to LatLng(12.9398, 77.5908),
    "Cloudnine, Jayanagar" to LatLng(12.9298, 77.5841),
    "Columbia Asia, Hebbal" to LatLng(13.0497, 77.5891),
    "Ramaiah Memorial Hospital" to LatLng(13.0304, 77.5645),
    "Baptist Hospital" to LatLng(13.0312, 77.5891),
    "KC General Hospital" to LatLng(12.9926, 77.5694),
    "Bowring Hospital" to LatLng(12.9841, 77.6033),
    "ESI Hospital, Rajajinagar" to LatLng(12.9891, 77.5533)
)

// ============================================================
// THEME
// ============================================================

val BloodRed  = Color(0xFFD32F2F)
val RedDark   = Color(0xFFB71C1C)
val GreenOk   = Color(0xFF2E7D32)
val AmberWarn = Color(0xFFFF8F00)

private val LightColors = lightColorScheme(
    primary          = BloodRed,
    onPrimary        = Color.White,
    secondary        = AmberWarn,
    background       = Color(0xFFFFF8F7),
    surface          = Color.White
)

@Composable
fun RaktaSevaTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = LightColors, content = content)

// ============================================================
// MAIN ACTIVITY
// ============================================================

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { RaktaSevaTheme { AppNavigator() } }
    }
}

@Composable
fun AppNavigator() {
    var startDestination by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        startDestination = try {
            when {
                FB.uid == null -> "auth"
                FB.db.collection("users").document(FB.uid!!).get().await().exists() -> "home"
                else -> "register"
            }
        } catch (_: Exception) { "auth" }
    }

    if (startDestination == null) {
        Box(Modifier.fillMaxSize().background(BloodRed), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Color.White)
        }
        return
    }

    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = startDestination!!) {
        composable("auth")         { AuthScreen(nav) }
        composable("register")     { RegisterScreen(nav) }
        composable("home")         { HomeScreen(nav) }
        composable("post")         { PostRequestScreen(nav) }
        composable("detail/{id}")  { back ->
            RequestDetailScreen(nav, back.arguments?.getString("id") ?: "")
        }
        composable("profile")      { ProfileScreen(nav) }
        composable("my_requests")  { MyRequestsScreen(nav) }
    }
}

// ============================================================
// AUTH SCREEN
// ============================================================

@Composable
fun AuthScreen(navController: NavController) {
    val activity = LocalContext.current as Activity
    var phone by remember { mutableStateOf("+91") }
    var otp by remember { mutableStateOf("") }
    var verificationId by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(BloodRed, RedDark)))) {
        Column(
            Modifier.fillMaxSize().padding(28.dp).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text("🩸", fontSize = 64.sp)
            Text("Rakta-Seva Connect", style = MaterialTheme.typography.headlineSmall, color = Color.White, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(40.dp))

            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (verificationId == null) {
                        Text("Mobile Number", fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("+91") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(16.dp))
                        Button(
                            onClick = {
                                if (phone.length > 9) {
                                    isLoading = true; errorMsg = ""
                                    val opts = PhoneAuthOptions.newBuilder(FB.auth)
                                        .setPhoneNumber(phone).setTimeout(60L, TimeUnit.SECONDS).setActivity(activity)
                                        .setCallbacks(object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
                                            override fun onVerificationCompleted(c: PhoneAuthCredential) {
                                                FB.auth.signInWithCredential(c).addOnCompleteListener {
                                                    if (it.isSuccessful) navController.navigate("register") { popUpTo(0) }
                                                }
                                            }
                                            override fun onVerificationFailed(e: FirebaseException) { isLoading = false; errorMsg = e.message ?: "Error" }
                                            override fun onCodeSent(id: String, t: PhoneAuthProvider.ForceResendingToken) { verificationId = id; isLoading = false }
                                        }).build()
                                    PhoneAuthProvider.verifyPhoneNumber(opts)
                                }
                            },
                            modifier = Modifier.fillMaxWidth().height(50.dp),
                            enabled = !isLoading
                        ) {
                            if (isLoading) CircularProgressIndicator(Modifier.size(20.dp), color = Color.White) else Text("Send OTP")
                        }
                    } else {
                        Text("Verify OTP", fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(value = otp, onValueChange = { otp = it }, label = { Text("6-digit code") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(16.dp))
                        Button(
                            onClick = {
                                if (otp.length == 6) {
                                    isLoading = true
                                    val cred = PhoneAuthProvider.getCredential(verificationId!!, otp)
                                    FB.auth.signInWithCredential(cred).addOnCompleteListener { task ->
                                        if (task.isSuccessful) {
                                            scope.launch {
                                                val doc = FB.db.collection("users").document(FB.uid!!).get().await()
                                                if (doc.exists()) navController.navigate("home") { popUpTo(0) }
                                                else navController.navigate("register") { popUpTo(0) }
                                            }
                                        } else { isLoading = false; errorMsg = "Invalid OTP" }
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth().height(50.dp),
                            enabled = !isLoading
                        ) {
                            if (isLoading) CircularProgressIndicator(Modifier.size(20.dp), color = Color.White) else Text("Verify")
                        }
                        TextButton(onClick = { verificationId = null }) { Text("Change Number", color = BloodRed) }
                    }
                    if (errorMsg.isNotEmpty()) Text(errorMsg, color = Color.Red, fontSize = 12.sp)
                }
            }
        }
    }
}

// ============================================================
// REGISTER SCREEN
// ============================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RegisterScreen(navController: NavController) {
    var name by remember { mutableStateOf("") }
    var blood by remember { mutableStateOf("A+") }
    var isLoading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Scaffold(topBar = { TopAppBar(title = { Text("Setup Profile") }) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).padding(24.dp).verticalScroll(rememberScrollState())) {
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Full Name") }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(20.dp))
            Text("Select Blood Group")
            BloodGroups.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { bg ->
                        FilterChip(selected = blood == bg, onClick = { blood = bg }, label = { Text(bg) }, modifier = Modifier.weight(1f))
                    }
                }
            }
            Spacer(Modifier.height(40.dp))
            Button(
                onClick = {
                    isLoading = true
                    scope.launch {
                        val user = User(uid = FB.uid!!, name = name, bloodGroup = blood, phone = FB.auth.currentUser?.phoneNumber ?: "")
                        FB.db.collection("users").document(FB.uid!!).set(user).await()
                        navController.navigate("home") { popUpTo(0) }
                    }
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                enabled = name.isNotBlank() && !isLoading
            ) {
                if (isLoading) CircularProgressIndicator(Modifier.size(20.dp), color = Color.White) else Text("Complete")
            }
        }
    }
}

// ============================================================
// HOME SCREEN
// ============================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(navController: NavController) {
    var rawRequests by remember { mutableStateOf<List<BloodRequest>>(emptyList()) }
    var userLat by remember { mutableDoubleStateOf(0.0) }
    var userLng by remember { mutableDoubleStateOf(0.0) }
    var isLocating by remember { mutableStateOf(false) }
    val ctx = LocalContext.current

    val fusedLocationClient: FusedLocationProviderClient = remember { LocationServices.getFusedLocationProviderClient(ctx) }
    
    val fetchLocation = {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            isLocating = true
            
            fusedLocationClient.lastLocation.addOnSuccessListener { loc ->
                if (loc != null && userLat == 0.0) {
                    userLat = loc.latitude; userLng = loc.longitude
                }
            }
            
            fusedLocationClient.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, null)
                .addOnSuccessListener { loc ->
                    if (loc != null) {
                        userLat = loc.latitude
                        userLng = loc.longitude
                    }
                    isLocating = false
                }
                .addOnFailureListener { 
                    isLocating = false 
                }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { perms ->
        if (perms.values.any { it }) fetchLocation()
        else isLocating = false
    }

    LaunchedEffect(Unit) {
        if (FB.uid == null) { navController.navigate("auth") { popUpTo(0) }; return@LaunchedEffect }
        
        FB.db.collection("requests")
            .whereEqualTo("open", true)
            .addSnapshotListener { snap, err ->
                if (err != null) return@addSnapshotListener
                if (snap != null) {
                    rawRequests = snap.documents.mapNotNull { it.toObject(BloodRequest::class.java)?.copy(id = it.id) }
                }
            }
        
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            fetchLocation()
        } else {
            permissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }

    val requests = remember(rawRequests, userLat, userLng) {
        rawRequests.sortedWith(
            compareByDescending<BloodRequest> { it.urgency == "HIGH" }
            .thenBy { if (userLat != 0.0) haversineKm(userLat, userLng, it.lat, it.lng) else 0.0 }
            .thenByDescending { it.createdAt }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { 
                    Column {
                        Text("Rakta-Seva", fontWeight = FontWeight.Bold, color = Color.White)
                        val status = when {
                            isLocating -> "Detecting location..."
                            userLat == 0.0 -> "Showing all requests"
                            else -> "Showing nearby & recent"
                        }
                        Text(status, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(0.7f))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = BloodRed),
                actions = {
                    IconButton(onClick = { fetchLocation() }) { Icon(Icons.Default.Refresh, "Refresh", tint = Color.White) }
                    IconButton(onClick = { navController.navigate("profile") }) { Icon(Icons.Default.AccountCircle, "Profile", tint = Color.White) }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { navController.navigate("post") }, 
                containerColor = BloodRed, 
                contentColor = Color.White,
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Default.Add, null)
                Spacer(Modifier.width(8.dp))
                Text("Request Blood", fontWeight = FontWeight.Bold)
            }
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(selected = true, onClick = {}, icon = { Icon(Icons.Default.Home, null) }, label = { Text("Home") })
                NavigationBarItem(selected = false, onClick = { navController.navigate("my_requests") }, icon = { Icon(Icons.AutoMirrored.Filled.List, null) }, label = { Text("My Requests") })
                NavigationBarItem(selected = false, onClick = { navController.navigate("profile") }, icon = { Icon(Icons.Default.Person, null) }, label = { Text("Profile") })
            }
        }
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) {
            if (requests.isEmpty() && !isLocating) {
                Column(modifier = Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("✅", fontSize = 48.sp)
                    Text("No active requests found", fontWeight = FontWeight.Bold)
                    Text("Everything looks clear for now.", style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                }
            } else {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(requests, key = { it.id }) { req ->
                        RequestCard(req, userLat, userLng) { navController.navigate("detail/${req.id}") }
                    }
                    item { Spacer(Modifier.height(80.dp)) }
                }
            }
            
            if (isLocating) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter), color = BloodRed)
            }
        }
    }
}

@Composable
fun RequestCard(req: BloodRequest, uLat: Double, uLng: Double, onClick: () -> Unit) {
    val dist = haversineKm(uLat, uLng, req.lat, req.lng)
    
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick), elevation = CardDefaults.cardElevation(2.dp)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(color = BloodRed, shape = CircleShape, modifier = Modifier.size(50.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Text(req.bloodGroup, color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(req.hospital.ifBlank { "Hospital" }, fontWeight = FontWeight.Bold, maxLines = 1)
                Text("${req.units} units · ${req.urgency}", style = MaterialTheme.typography.bodySmall)
                if (uLat != 0.0 && req.lat != 0.0 && dist < 500) {
                    Text("📍 ${fmtDist(dist)} away", color = BloodRed, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Color.Gray)
        }
        if (req.urgency == "HIGH") LinearProgressIndicator(progress = { 1f }, modifier = Modifier.fillMaxWidth().height(3.dp), color = BloodRed)
    }
}

// ============================================================
// POST REQUEST SCREEN
// ============================================================

@SuppressLint("MissingPermission")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PostRequestScreen(navController: NavController) {
    var hospital by remember { mutableStateOf("") }
    var blood by remember { mutableStateOf("O+") }
    var units by remember { mutableIntStateOf(1) }
    var urgency by remember { mutableStateOf("HIGH") }
    var pinLat by remember { mutableDoubleStateOf(12.9716) }
    var pinLng by remember { mutableDoubleStateOf(77.5946) }
    var isDetecting by remember { mutableStateOf(false) }
    var isPosting by remember { mutableStateOf(false) }
    
    val markerState = rememberMarkerState(position = LatLng(pinLat, pinLng))
    val camState = rememberCameraPositionState { position = CameraPosition.fromLatLngZoom(LatLng(pinLat, pinLng), 14f) }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    val fusedClient: FusedLocationProviderClient = remember { LocationServices.getFusedLocationProviderClient(ctx) }

    val detectLocation = {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            isDetecting = true
            fusedClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
                .addOnSuccessListener { loc ->
                    loc?.let {
                        pinLat = it.latitude; pinLng = it.longitude
                        markerState.position = LatLng(pinLat, pinLng)
                        camState.position = CameraPosition.fromLatLngZoom(LatLng(pinLat, pinLng), 16f)
                    }
                    isDetecting = false
                }
                .addOnFailureListener { isDetecting = false }
        }
    }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { perms ->
        if (perms.values.any { it }) detectLocation()
    }

    LaunchedEffect(Unit) {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            permLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        } else {
            detectLocation()
        }
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("New Request", color = Color.White, fontWeight = FontWeight.Bold) },
            navigationIcon = { IconButton(onClick = { navController.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = Color.White) } },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = BloodRed)
        )
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).padding(16.dp).verticalScroll(rememberScrollState())) {
            OutlinedTextField(value = hospital, onValueChange = { hospital = it }, label = { Text("Hospital Name") }, modifier = Modifier.fillMaxWidth())
            
            Spacer(Modifier.height(8.dp))
            Text("Quick Select (Bangalore)", style = MaterialTheme.typography.labelSmall)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BangaloreHospitals.forEach { (name, pos) ->
                    SuggestionChip(
                        onClick = {
                            hospital = name
                            pinLat = pos.latitude; pinLng = pos.longitude
                            markerState.position = pos
                            camState.position = CameraPosition.fromLatLngZoom(pos, 16f)
                        },
                        label = { Text(name) }
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Hospital Location", fontWeight = FontWeight.Bold)
                TextButton(onClick = { detectLocation() }) {
                    if (isDetecting) CircularProgressIndicator(Modifier.size(16.dp), color = BloodRed) 
                    else Row { Icon(Icons.Default.MyLocation, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Auto Detect") }
                }
            }
            Card(Modifier.fillMaxWidth().height(250.dp).clip(RoundedCornerShape(12.dp))) {
                GoogleMap(
                    modifier = Modifier.fillMaxSize(),
                    cameraPositionState = camState,
                    onMapClick = { latLng ->
                        pinLat = latLng.latitude; pinLng = latLng.longitude
                        markerState.position = latLng
                    }
                ) {
                    Marker(state = markerState, title = hospital.ifBlank { "Location" })
                }
            }
            
            Spacer(Modifier.height(16.dp))
            Text("Blood Group", fontWeight = FontWeight.SemiBold)
            BloodGroups.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { bg ->
                        FilterChip(selected = blood == bg, onClick = { blood = bg }, label = { Text(bg) }, modifier = Modifier.weight(1f))
                    }
                }
            }
            
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Units: $units", Modifier.weight(1f), fontWeight = FontWeight.Bold)
                IconButton(onClick = { if (units > 1) units-- }) { Icon(Icons.Filled.Remove, null) }
                IconButton(onClick = { if (units < 10) units++ }) { Icon(Icons.Default.Add, null) }
            }

            Spacer(Modifier.height(16.dp))
            Text("Urgency", fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("HIGH" to "High", "MEDIUM" to "Med", "LOW" to "Low").forEach { (v, l) ->
                    FilterChip(selected = urgency == v, onClick = { urgency = v }, label = { Text(l) })
                }
            }
            
            Spacer(Modifier.height(24.dp))
            Button(
                onClick = {
                    isPosting = true
                    scope.launch {
                        try {
                            val userDoc = FB.db.collection("users").document(FB.uid!!).get().await()
                            val user = userDoc.toObject(User::class.java)
                            val ref = FB.db.collection("requests").document()
                            val req = BloodRequest(
                                id = ref.id, uid = FB.uid!!, hospital = hospital.trim(), bloodGroup = blood,
                                units = units, urgency = urgency, lat = pinLat, lng = pinLng,
                                createdAt = System.currentTimeMillis(), posterName = user?.name ?: "Anonymous", posterPhone = user?.phone ?: ""
                            )
                            ref.set(req).await()
                            navController.popBackStack()
                        } catch (_: Exception) { isPosting = false }
                    }
                },
                modifier = Modifier.fillMaxWidth().height(56.dp),
                enabled = hospital.isNotBlank() && !isPosting,
                colors = ButtonDefaults.buttonColors(containerColor = BloodRed)
            ) {
                if (isPosting) CircularProgressIndicator(color = Color.White) else Text("Post Request", fontWeight = FontWeight.Bold)
            }
        }
    }
}

// ============================================================
// DETAIL SCREEN
// ============================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RequestDetailScreen(navController: NavController, requestId: String) {
    var request by remember { mutableStateOf<BloodRequest?>(null) }
    var acceptances by remember { mutableStateOf<List<Acceptance>>(emptyList()) }
    var isAccepting by remember { mutableStateOf(false) }
    var hasAccepted by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current

    LaunchedEffect(requestId) {
        val doc = FB.db.collection("requests").document(requestId).get().await()
        val req = doc.toObject(BloodRequest::class.java)
        request = req
        
        val accs = FB.db.collection("acceptances").whereEqualTo("requestId", requestId).whereEqualTo("donorId", FB.uid).get().await()
        hasAccepted = !accs.isEmpty

        if (req?.uid == FB.uid) {
            FB.db.collection("acceptances").whereEqualTo("requestId", requestId).addSnapshotListener { snap, _ ->
                if (snap != null) {
                    acceptances = snap.documents.mapNotNull { it.toObject(Acceptance::class.java) }
                }
            }
        }
    }

    Scaffold(topBar = { 
        TopAppBar(
            title = { Text("Details", color = Color.White, fontWeight = FontWeight.Bold) },
            navigationIcon = { IconButton(onClick = { navController.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = Color.White) } },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = BloodRed)
        )
    }) { pad ->
        if (request == null) {
            Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator(color = BloodRed) }
        } else {
            val req = request!!
            Column(Modifier.fillMaxSize().padding(pad).padding(16.dp).verticalScroll(rememberScrollState())) {
                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = BloodRed.copy(0.1f))) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(color = BloodRed, shape = CircleShape, modifier = Modifier.size(60.dp)) {
                            Box(contentAlignment = Alignment.Center) { Text(req.bloodGroup, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold) }
                        }
                        Spacer(Modifier.width(16.dp))
                        Column {
                            Text(req.hospital, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                            Text("${req.units} units required", color = Color.Gray)
                        }
                    }
                }
                
                Spacer(Modifier.height(16.dp))
                Button(onClick = {
                    val gmmIntentUri = "google.navigation:q=${req.lat},${req.lng}".toUri()
                    val mapIntent = Intent(Intent.ACTION_VIEW, gmmIntentUri).setPackage("com.google.android.apps.maps")
                    ctx.startActivity(mapIntent)
                }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.LocationOn, null); Spacer(Modifier.width(8.dp)); Text("Open in Maps")
                }

                Spacer(Modifier.height(24.dp))
                if (req.uid != FB.uid) {
                    if (hasAccepted) {
                        Button(onClick = { 
                            ctx.startActivity(Intent(Intent.ACTION_DIAL, "tel:${req.posterPhone}".toUri()))
                        }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = GreenOk)) {
                            Icon(Icons.Default.Call, null); Spacer(Modifier.width(8.dp)); Text("Call Requester")
                        }
                    } else {
                        Button(
                            onClick = {
                                isAccepting = true
                                scope.launch {
                                    val userDoc = FB.db.collection("users").document(FB.uid!!).get().await()
                                    val user = userDoc.toObject(User::class.java)
                                    val acc = Acceptance(requestId = requestId, donorId = FB.uid!!, donorName = user?.name ?: "Anonymous", donorPhone = user?.phone ?: "", donorBloodGroup = user?.bloodGroup ?: "")
                                    FB.db.collection("acceptances").add(acc).await()
                                    hasAccepted = true; isAccepting = false
                                }
                            },
                            modifier = Modifier.fillMaxWidth().height(56.dp),
                            enabled = !isAccepting && req.open,
                            colors = ButtonDefaults.buttonColors(containerColor = BloodRed)
                        ) {
                            if (isAccepting) CircularProgressIndicator(color = Color.White) else Text("🩸 I Can Donate", fontWeight = FontWeight.Bold)
                        }
                    }
                } else {
                    Text("Donors Who Accepted", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    if (acceptances.isEmpty()) {
                        Text("No one has accepted yet.", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                    } else {
                        acceptances.forEach { acc ->
                            Card(Modifier.fillMaxWidth().padding(vertical = 4.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Person, null, tint = BloodRed)
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(acc.donorName, fontWeight = FontWeight.Bold)
                                        Text(acc.donorPhone, style = MaterialTheme.typography.labelSmall)
                                    }
                                    IconButton(onClick = { ctx.startActivity(Intent(Intent.ACTION_DIAL, "tel:${acc.donorPhone}".toUri())) }) {
                                        Icon(Icons.Default.Call, null, tint = GreenOk)
                                    }
                                }
                            }
                        }
                    }
                    
                    Spacer(Modifier.height(16.dp))
                    if (req.open) {
                        Button(onClick = {
                            scope.launch {
                                FB.db.collection("requests").document(requestId).update("open", false).await()
                                request = req.copy(open = false)
                            }
                        }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = GreenOk)) {
                            Text("Mark as Fulfilled")
                        }
                    } else {
                        Text("This request is CLOSED", color = Color.Gray, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

// ============================================================
// PROFILE & MY REQUESTS
// ============================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(navController: NavController) {
    var name by remember { mutableStateOf("") }
    var blood by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var isSaving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        if (FB.uid != null) {
            val u = FB.db.collection("users").document(FB.uid!!).get().await().toObject(User::class.java)
            name = u?.name ?: ""; blood = u?.bloodGroup ?: ""; phone = u?.phone ?: ""
        }
    }

    Scaffold(topBar = { 
        TopAppBar(
            title = { Text("Profile", color = Color.White, fontWeight = FontWeight.Bold) },
            navigationIcon = { IconButton(onClick = { navController.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = Color.White) } },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = BloodRed)
        )
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).padding(24.dp).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Default.AccountCircle, null, Modifier.size(100.dp), tint = BloodRed)
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Full Name") }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(value = phone, onValueChange = { }, label = { Text("Phone Number") }, modifier = Modifier.fillMaxWidth(), enabled = false)
            Spacer(Modifier.height(16.dp))
            Text("Blood Group", modifier = Modifier.align(Alignment.Start), fontWeight = FontWeight.SemiBold)
            BloodGroups.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { bg ->
                        FilterChip(selected = blood == bg, onClick = { blood = bg }, label = { Text(bg) }, modifier = Modifier.weight(1f))
                    }
                }
            }
            Spacer(Modifier.height(32.dp))
            Button(
                onClick = {
                    isSaving = true
                    scope.launch {
                        FB.db.collection("users").document(FB.uid!!).update("name", name, "bloodGroup", blood).await()
                        isSaving = false
                    }
                },
                modifier = Modifier.fillMaxWidth().height(50.dp),
                enabled = !isSaving && name.isNotBlank() && blood.isNotBlank()
            ) {
                if (isSaving) CircularProgressIndicator(Modifier.size(20.dp), color = Color.White) else Text("Save Changes")
            }
            Spacer(Modifier.height(16.dp))
            OutlinedButton(onClick = { FB.auth.signOut(); navController.navigate("auth") { popUpTo(0) } }, modifier = Modifier.fillMaxWidth()) {
                Text("Sign Out", color = BloodRed)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyRequestsScreen(navController: NavController) {
    var list by remember { mutableStateOf<List<BloodRequest>>(emptyList()) }
    LaunchedEffect(Unit) {
        FB.db.collection("requests").whereEqualTo("uid", FB.uid).addSnapshotListener { snap, _ ->
            if (snap != null) list = snap.documents.mapNotNull { it.toObject(BloodRequest::class.java)?.copy(id = it.id) }.sortedByDescending { it.createdAt }
        }
    }
    Scaffold(topBar = { 
        TopAppBar(
            title = { Text("My Requests", color = Color.White, fontWeight = FontWeight.Bold) },
            navigationIcon = { IconButton(onClick = { navController.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = Color.White) } },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = BloodRed)
        )
    }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(list) { req ->
                Card(Modifier.fillMaxWidth().clickable { navController.navigate("detail/${req.id}") }) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(color = BloodRed, shape = CircleShape, modifier = Modifier.size(40.dp)) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(req.bloodGroup, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(req.hospital.ifBlank { "Hospital" }, fontWeight = FontWeight.Bold)
                            Text(if (req.open) "OPEN" else "CLOSED", color = if (req.open) GreenOk else Color.Gray, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}
