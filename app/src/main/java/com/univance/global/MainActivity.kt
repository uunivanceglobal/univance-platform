package com.univance.global

import android.os.Bundle
import android.content.Intent
import android.net.Uri
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.storage.FirebaseStorage
import java.util.UUID
import java.time.Instant
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.crashlytics.FirebaseCrashlytics
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    private var auth: FirebaseAuth? = null
    private var startPage by mutableStateOf("Home")
    private var signedInUser by mutableStateOf<FirebaseUser?>(null)
    private var upgradedAccount by mutableStateOf(false)
    private var updateInfo by mutableStateOf<UpdateInfo?>(null)
    private var analyticsEnabled by mutableStateOf(false)
    private var profileListener: ListenerRegistration? = null
    private val googleSignInLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            try {
                val account = GoogleSignIn.getSignedInAccountFromIntent(result.data).getResult(ApiException::class.java)
                val credential = GoogleAuthProvider.getCredential(account.idToken, null)
                auth?.signInWithCredential(credential)?.addOnCompleteListener { task ->
                    if (task.isSuccessful) {
                        signedInUser = auth?.currentUser
                        Toast.makeText(this, "Welcome to Univance", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(this, task.exception?.localizedMessage ?: "Google sign-in failed", Toast.LENGTH_LONG).show()
                    }
                }
            } catch (error: ApiException) {
                Toast.makeText(this, "Google sign-in cancelled or unavailable", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun applyDeepLink(intent: Intent?) {
        if (intent?.getBooleanExtra("open_notifications", false) == true || intent?.action == "OPEN_NOTIFICATIONS") { startPage = "Notifications"; return }
        val requested = intent?.data?.getQueryParameter("page") ?: return
        val allowed = setOf("Home", "Search", "Activity", "Profile", "Notifications", "Help & Support", "Book Your Tickets", "Marketplace", "Daily Activities", "Promotions", "Discover Your World", "Live Streaming", "Upgrade Your Account")
        if (requested in allowed) startPage = requested
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyDeepLink(intent)
    }

    private fun syncSignedInUser(user: FirebaseUser) {
        val profile = FirebaseFirestore.getInstance().collection("users").document(user.uid)
        profileListener?.remove()
        profileListener = profile.addSnapshotListener { snapshot, _ ->
            upgradedAccount = snapshot?.getBoolean("entitlements.upgraded") == true
        }
        profile.get().addOnSuccessListener { snapshot ->
            if (!snapshot.exists()) {
                profile.set(mapOf(
                    "displayName" to (user.displayName ?: ""),
                    "email" to (user.email ?: ""),
                    "photoURL" to (user.photoUrl?.toString() ?: ""),
                    "language" to "English",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ))
            }
        }
        FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
            FirebaseFunctions.getInstance().getHttpsCallable("registerDeviceToken")
                .call(mapOf("token" to token, "platform" to "android"))
        }
    }

    private fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
            && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 4103)
        }
    }

    private fun startGoogleSignIn() {
        if (auth == null) {
            Toast.makeText(this, "Firebase setup is required before Google sign-in can be used.", Toast.LENGTH_LONG).show()
            return
        }
        val options = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            .requestIdToken("330047816763-n2hfvi9hqti722it02u3ca2m97bdlqld.apps.googleusercontent.com")
            .build()
        googleSignInLauncher.launch(GoogleSignIn.getClient(this, options).signInIntent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyDeepLink(intent)
        if (FirebaseApp.initializeApp(this) != null) {
            analyticsEnabled = getSharedPreferences("univance_prefs", 0).getBoolean("analytics_enabled", false)
            FirebaseAnalytics.getInstance(this).setAnalyticsCollectionEnabled(analyticsEnabled)
            FirebaseCrashlytics.getInstance().setCrashlyticsCollectionEnabled(analyticsEnabled)
            FirebaseFirestore.getInstance().collection("appConfig").document("current").get().addOnSuccessListener { config ->
                val minimum = (config.getLong("minimumVersionCode") ?: 1L).toInt()
                if (minimum > BuildConfig.VERSION_CODE) {
                    updateInfo = UpdateInfo(
                        config.getString("latestVersionName") ?: "New version",
                        config.getString("message") ?: "Please update Univance to continue.",
                        config.getString("updateUrl") ?: "",
                        config.getBoolean("forceUpdate") == true
                    )
                }
            }
            auth = FirebaseAuth.getInstance()
            signedInUser = auth?.currentUser
            auth?.addAuthStateListener { state ->
                signedInUser = state.currentUser
                if (state.currentUser != null) { syncSignedInUser(state.currentUser!!); ensureNotificationPermission() }
                else { profileListener?.remove(); profileListener = null; upgradedAccount = false }
            }
        }
        setContent {
            UnivanceApp(
                initialPage = startPage,
                user = signedInUser,
                onGoogleSignIn = { startGoogleSignIn() },
                upgraded = upgradedAccount,
                updateInfo = updateInfo,
                analyticsEnabled = analyticsEnabled,
                onAnalyticsChange = { enabled ->
                    analyticsEnabled = enabled
                    getSharedPreferences("univance_prefs", 0).edit().putBoolean("analytics_enabled", enabled).apply()
                    if (FirebaseApp.getApps(this).isNotEmpty()) {
                        FirebaseAnalytics.getInstance(this).setAnalyticsCollectionEnabled(enabled)
                        FirebaseCrashlytics.getInstance().setCrashlyticsCollectionEnabled(enabled)
                    }
                },
                onDismissUpdate = { updateInfo = null },
            onSignOut = {
                    auth?.signOut()
                    GoogleSignIn.getClient(this, GoogleSignInOptions.DEFAULT_SIGN_IN).signOut()
                    signedInUser = null
                    upgradedAccount = false
                }
            )
        }
    }
}

private val midnight = Color(0xFF080E1D)
private val panel = Color(0xFF111C31)
private val panel2 = Color(0xFF172640)
private val ice = Color(0xFFEAF1FF)
private val muted = Color(0xFF92A4C3)
private val cyan = Color(0xFF69D9E8)
private val violet = Color(0xFF9A8CFF)

private data class Feature(
    val title: String, val subtitle: String, val icon: ImageVector,
    val accent: Color, val page: String, val premium: Boolean = false
)

private val featureList = listOf(
    Feature("Live Streaming", "Watch • Sports • Shows", Icons.Default.PlayCircle, Color(0xFF63D9E8), "Live Streaming"),
    Feature("Book Your Tickets", "Travel across Pakistan", Icons.Default.ConfirmationNumber, Color(0xFFFFC875), "Book Your Tickets", true),
    Feature("Discover Your World", "Explore global opportunities", Icons.Default.Explore, Color(0xFF9D91FF), "Discover Your World", true),
    Feature("Marketplace", "Discover global brands", Icons.Default.Store, Color(0xFFFF8EB2), "Marketplace"),
    Feature("Daily Activities", "Tasks and participation", Icons.Default.TaskAlt, Color(0xFF79D7A6), "Daily Activities"),
    Feature("Promotions", "Selected offers & updates", Icons.Default.LocalOffer, Color(0xFFFFA66E), "Promotions")
)

private fun copyFor(language: String, key: String): String {
    val ur = mapOf(
        "Welcome to a wider world" to "ایک وسیع دنیا میں خوش آمدید",
        "Your world. Connected." to "آپ کی دنیا، آپس میں منسلک",
        "Explore experiences" to "نئے تجربات دریافت کریں",
        "Discover more" to "مزید دریافت کریں",
        "Search Univance" to "Univance میں تلاش کریں",
        "Home" to "ہوم", "Search" to "تلاش", "Activity" to "سرگرمیاں", "Profile" to "پروفائل",
        "Notifications" to "اطلاعات", "Help & Support" to "مدد اور معاونت",
        "Upgrade Your Account" to "اپنا اکاؤنٹ اپ گریڈ کریں",
        "Language" to "زبان", "Appearance" to "ظاہری انداز", "Dark appearance" to "ڈارک تھیم",
        "Coming soon" to "جلد دستیاب ہوگا", "Back to home" to "ہوم پر واپس جائیں",
        "No active items yet" to "فی الحال کوئی فعال چیز موجود نہیں",
        "A global experience is taking shape." to "ایک عالمی تجربہ تشکیل پا رہا ہے۔",
        "Your profile" to "آپ کا پروفائل", "Continue with Google" to "گوگل کے ذریعے جاری رکھیں",
        "Sign out" to "سائن آؤٹ", "Your activity" to "آپ کی سرگرمیاں",
        "Search across Univance" to "Univance میں تلاش کریں"
    )
    val ar = mapOf(
        "Welcome to a wider world" to "مرحباً بك في عالم أوسع",
        "Your world. Connected." to "عالمك، متصل",
        "Explore experiences" to "اكتشف التجارب",
        "Discover more" to "اكتشف المزيد",
        "Search Univance" to "ابحث في Univance",
        "Home" to "الرئيسية", "Search" to "بحث", "Activity" to "النشاط", "Profile" to "الملف الشخصي",
        "Notifications" to "الإشعارات", "Help & Support" to "المساعدة والدعم",
        "Upgrade Your Account" to "ترقية حسابك", "Language" to "اللغة",
        "Dark appearance" to "الوضع الداكن", "Coming soon" to "قريباً",
        "Back to home" to "العودة للرئيسية", "No active items yet" to "لا توجد عناصر نشطة حالياً",
        "Your profile" to "ملفك الشخصي", "Continue with Google" to "المتابعة باستخدام Google",
        "Sign out" to "تسجيل الخروج", "Your activity" to "نشاطك",
        "Search across Univance" to "ابحث في Univance"
    )
    val es = mapOf(
        "Welcome to a wider world" to "Bienvenido a un mundo más amplio",
        "Your world. Connected." to "Tu mundo. Conectado.",
        "Explore experiences" to "Explora experiencias",
        "Discover more" to "Descubrir más",
        "Search Univance" to "Buscar en Univance",
        "Home" to "Inicio", "Search" to "Buscar", "Activity" to "Actividad", "Profile" to "Perfil",
        "Notifications" to "Notificaciones", "Help & Support" to "Ayuda y soporte",
        "Upgrade Your Account" to "Mejorar tu cuenta", "Language" to "Idioma",
        "Dark appearance" to "Modo oscuro", "Coming soon" to "Próximamente",
        "Back to home" to "Volver al inicio", "No active items yet" to "Aún no hay elementos activos",
        "Your profile" to "Tu perfil", "Continue with Google" to "Continuar con Google",
        "Sign out" to "Cerrar sesión", "Your activity" to "Tu actividad",
        "Search across Univance" to "Buscar en Univance"
    )
    val zh = mapOf(
        "Welcome to a wider world" to "欢迎来到更广阔的世界",
        "Your world. Connected." to "连接你的世界",
        "Explore experiences" to "探索精彩体验",
        "Discover more" to "了解更多",
        "Search Univance" to "搜索 Univance",
        "Home" to "首页", "Search" to "搜索", "Activity" to "活动", "Profile" to "个人资料",
        "Notifications" to "通知", "Help & Support" to "帮助与支持",
        "Upgrade Your Account" to "升级账户", "Language" to "语言",
        "Dark appearance" to "深色模式", "Coming soon" to "即将推出",
        "Back to home" to "返回首页", "No active items yet" to "暂无活动内容",
        "Your profile" to "你的个人资料", "Continue with Google" to "使用 Google 继续",
        "Sign out" to "退出登录", "Your activity" to "你的活动",
        "Search across Univance" to "搜索 Univance"
    )
    val hi = mapOf(
        "Welcome to a wider world" to "एक विस्तृत दुनिया में आपका स्वागत है",
        "Your world. Connected." to "आपकी दुनिया, जुड़ी हुई",
        "Explore experiences" to "अनुभव खोजें",
        "Discover more" to "और जानें",
        "Search Univance" to "Univance में खोजें",
        "Home" to "होम", "Search" to "खोज", "Activity" to "गतिविधि", "Profile" to "प्रोफ़ाइल",
        "Notifications" to "सूचनाएँ", "Help & Support" to "सहायता और समर्थन",
        "Upgrade Your Account" to "अपना खाता अपग्रेड करें", "Language" to "भाषा",
        "Dark appearance" to "डार्क मोड", "Coming soon" to "जल्द आ रहा है",
        "Back to home" to "होम पर वापस जाएँ", "No active items yet" to "अभी कोई सक्रिय आइटम नहीं",
        "Your profile" to "आपकी प्रोफ़ाइल", "Continue with Google" to "Google के साथ जारी रखें",
        "Sign out" to "साइन आउट", "Your activity" to "आपकी गतिविधि",
        "Search across Univance" to "Univance में खोजें"
    )
    val dictionary = when (language) {
        "اردو" -> ur
        "العربية" -> ar
        "Español" -> es
        "中文" -> zh
        "हिन्दी" -> hi
        else -> emptyMap()
    }
    val extra = when (language) {
        "اردو" -> mapOf(
            "Departure city" to "روانگی کا شہر", "Destination city" to "منزل کا شہر", "Travel date (YYYY-MM-DD)" to "سفر کی تاریخ (YYYY-MM-DD)",
            "Passengers (1–12)" to "مسافروں کی تعداد (1–12)", "Contact number or email" to "رابطہ نمبر یا ای میل",
            "I need home pickup" to "مجھے گھر سے پک اپ چاہیے", "Pickup address" to "پک اپ کا پتہ",
            "Additional notes (optional)" to "اضافی تفصیل (اختیاری)", "Submit travel request" to "سفر کی درخواست جمع کریں",
            "Subject" to "موضوع", "Category" to "زمرہ", "Describe your issue" to "اپنا مسئلہ بیان کریں",
            "How can we help?" to "ہم آپ کی کیا مدد کر سکتے ہیں؟", "Create support request" to "سپورٹ درخواست بنائیں",
            "Attach image or PDF (under 10 MB)" to "تصویر یا PDF منسلک کریں (10 MB سے کم)",
            "Your activity" to "آپ کی سرگرمیاں", "No activity yet" to "ابھی کوئی سرگرمی نہیں",
            "Additional profile details" to "اضافی پروفائل تفصیلات", "Country" to "ملک", "Phone (optional)" to "فون (اختیاری)",
            "Short bio (optional)" to "مختصر تعارف (اختیاری)", "Save profile details" to "پروفائل محفوظ کریں"
        )
        "العربية" -> mapOf(
            "Departure city" to "مدينة المغادرة", "Destination city" to "مدينة الوصول", "Travel date (YYYY-MM-DD)" to "تاريخ السفر",
            "Passengers (1–12)" to "عدد المسافرين", "Contact number or email" to "رقم الهاتف أو البريد الإلكتروني",
            "I need home pickup" to "أحتاج إلى الاستلام من المنزل", "Pickup address" to "عنوان الاستلام",
            "Additional notes (optional)" to "ملاحظات إضافية (اختياري)", "Submit travel request" to "إرسال طلب السفر",
            "Subject" to "الموضوع", "Category" to "الفئة", "Describe your issue" to "صف المشكلة",
            "How can we help?" to "كيف يمكننا مساعدتك؟", "Create support request" to "إنشاء طلب دعم",
            "Attach image or PDF (under 10 MB)" to "إرفاق صورة أو PDF (أقل من 10 MB)",
            "Your activity" to "نشاطك", "No activity yet" to "لا يوجد نشاط بعد",
            "Additional profile details" to "تفاصيل إضافية للملف", "Country" to "البلد", "Phone (optional)" to "الهاتف (اختياري)",
            "Short bio (optional)" to "نبذة قصيرة (اختياري)", "Save profile details" to "حفظ تفاصيل الملف"
        )
        "Español" -> mapOf(
            "Departure city" to "Ciudad de salida", "Destination city" to "Ciudad de destino", "Travel date (YYYY-MM-DD)" to "Fecha de viaje",
            "Passengers (1–12)" to "Pasajeros (1–12)", "Contact number or email" to "Teléfono o correo electrónico",
            "I need home pickup" to "Necesito recogida en casa", "Pickup address" to "Dirección de recogida",
            "Additional notes (optional)" to "Notas adicionales (opcional)", "Submit travel request" to "Enviar solicitud de viaje",
            "Subject" to "Asunto", "Category" to "Categoría", "Describe your issue" to "Describe tu problema",
            "How can we help?" to "¿Cómo podemos ayudarte?", "Create support request" to "Crear solicitud de soporte",
            "Attach image or PDF (under 10 MB)" to "Adjuntar imagen o PDF (menos de 10 MB)",
            "Your activity" to "Tu actividad", "No activity yet" to "Aún no hay actividad",
            "Additional profile details" to "Detalles adicionales del perfil", "Country" to "País", "Phone (optional)" to "Teléfono (opcional)",
            "Short bio (optional)" to "Biografía breve (opcional)", "Save profile details" to "Guardar perfil"
        )
        "中文" -> mapOf(
            "Departure city" to "出发城市", "Destination city" to "目的地城市", "Travel date (YYYY-MM-DD)" to "出行日期",
            "Passengers (1–12)" to "乘客人数（1–12）", "Contact number or email" to "联系电话或电子邮箱",
            "I need home pickup" to "需要上门接送", "Pickup address" to "接送地址",
            "Additional notes (optional)" to "其他说明（可选）", "Submit travel request" to "提交出行请求",
            "Subject" to "主题", "Category" to "类别", "Describe your issue" to "描述你的问题",
            "How can we help?" to "我们如何帮助你？", "Create support request" to "创建支持请求",
            "Attach image or PDF (under 10 MB)" to "添加图片或 PDF（小于 10 MB）",
            "Your activity" to "你的活动", "No activity yet" to "暂无活动",
            "Additional profile details" to "其他个人资料", "Country" to "国家", "Phone (optional)" to "电话（可选）",
            "Short bio (optional)" to "个人简介（可选）", "Save profile details" to "保存资料"
        )
        "हिन्दी" -> mapOf(
            "Departure city" to "प्रस्थान शहर", "Destination city" to "गंतव्य शहर", "Travel date (YYYY-MM-DD)" to "यात्रा की तारीख",
            "Passengers (1–12)" to "यात्री (1–12)", "Contact number or email" to "संपर्क नंबर या ईमेल",
            "I need home pickup" to "मुझे घर से पिकअप चाहिए", "Pickup address" to "पिकअप का पता",
            "Additional notes (optional)" to "अतिरिक्त जानकारी (वैकल्पिक)", "Submit travel request" to "यात्रा अनुरोध भेजें",
            "Subject" to "विषय", "Category" to "श्रेणी", "Describe your issue" to "अपनी समस्या बताएं",
            "How can we help?" to "हम आपकी कैसे मदद कर सकते हैं?", "Create support request" to "सहायता अनुरोध बनाएं",
            "Attach image or PDF (under 10 MB)" to "छवि या PDF संलग्न करें (10 MB से कम)",
            "Your activity" to "आपकी गतिविधि", "No activity yet" to "अभी कोई गतिविधि नहीं",
            "Additional profile details" to "अतिरिक्त प्रोफ़ाइल विवरण", "Country" to "देश", "Phone (optional)" to "फ़ोन (वैकल्पिक)",
            "Short bio (optional)" to "संक्षिप्त परिचय (वैकल्पिक)", "Save profile details" to "प्रोफ़ाइल सहेजें"
        )
        else -> emptyMap()
    }
    val common = when (language) {
        "اردو" -> mapOf(
            "Univance update available" to "Univance کی نئی اپ ڈیٹ دستیاب ہے", "Update now" to "ابھی اپ ڈیٹ کریں", "Later" to "بعد میں",
            "A world of services, all in one place" to "تمام خدمات ایک ہی جگہ", "VIEW ALL" to "سب دیکھیں", "We're here whenever you need us" to "ہم آپ کی مدد کے لیے موجود ہیں",
            "Start a travel request" to "سفر کی درخواست شروع کریں", "Ticket requests are available to upgraded accounts." to "ٹکٹ کی درخواست صرف اپ گریڈ اکاؤنٹس کے لیے دستیاب ہے۔", "Global opportunities are available to upgraded accounts." to "عالمی مواقع صرف اپ گریڈ اکاؤنٹس کے لیے دستیاب ہیں۔",
            "Watch via authorized provider" to "مجاز فراہم کنندہ کے ذریعے دیکھیں", "Sign in to participate" to "شرکت کے لیے سائن اِن کریں", "Join activity" to "سرگرمی میں شامل ہوں",
            "Travel request" to "سفر کی درخواست", "Submit an enquiry. This does not issue or confirm a ticket." to "یہ صرف معلوماتی درخواست ہے؛ اس سے ٹکٹ جاری یا تصدیق نہیں ہوتا۔",
            "Ticket requests are currently reserved for upgraded accounts. No advance payment is collected here." to "فی الحال ٹکٹ کی درخواست صرف اپ گریڈ اکاؤنٹس کے لیے ہے۔ یہاں پیشگی ادائیگی نہیں لی جاتی۔",
            "Discover" to "دریافت کریں", "Search services and experiences" to "خدمات اور تجربات تلاش کریں", "Secure sign-in powered by Firebase Authentication." to "محفوظ سائن اِن Firebase Authentication کے ذریعے ہے۔",
            "Unlock more Univance experiences" to "Univance کے مزید تجربات حاصل کریں", "Sign in to add optional profile details." to "اختیاری پروفائل تفصیلات شامل کرنے کے لیے سائن اِن کریں۔",
            "Text size" to "متن کا سائز", "Your account session is protected by Firebase Authentication. Upgrade access is granted only by Univance administration." to "آپ کا اکاؤنٹ Firebase Authentication سے محفوظ ہے۔ اپ گریڈ رسائی صرف Univance انتظامیہ دیتی ہے۔",
            "Optional analytics & crash diagnostics" to "اختیاری تجزیات اور خرابیوں کی رپورٹ", "Optional aggregate metrics and crash reports. Disabled by default; no messages or personal content are collected." to "اجتماعی استعمال کے اعدادوشمار اور خرابیوں کی رپورٹ اختیاری ہیں۔ پہلے سے بند ہیں؛ پیغامات یا ذاتی مواد جمع نہیں ہوتا۔",
            "Your requests and updates will appear here." to "آپ کی درخواستیں اور اپ ڈیٹس یہاں دکھائی دیں گی۔", "Send a message to the Univance support team. Your request receives a tracking reference." to "Univance سپورٹ ٹیم کو پیغام بھیجیں۔ آپ کو ٹریکنگ حوالہ نمبر ملے گا۔",
            "Sign in with Google to create and track a support request." to "سپورٹ درخواست بنانے اور اس کی پیش رفت دیکھنے کے لیے Google سے سائن اِن کریں۔",
            "Sign in to view your notifications." to "اطلاعات دیکھنے کے لیے سائن اِن کریں۔", "Travel requests and support history" to "سفر کی درخواستیں اور سپورٹ ہسٹری",
            "Sign in to view your request history." to "درخواستوں کی ہسٹری دیکھنے کے لیے سائن اِن کریں۔", "Sign in to view this support conversation." to "یہ سپورٹ گفتگو دیکھنے کے لیے سائن اِن کریں۔",
            "Write a reply…" to "جواب لکھیں…", "Status" to "حیثیت", "Support request created" to "سپورٹ درخواست بن گئی", "Open attachment" to "منسلک فائل کھولیں", "This support request is closed." to "یہ سپورٹ درخواست بند ہو چکی ہے۔",
            "Officially configured brand catalogue" to "برانڈز کی ترتیب شدہ فہرست", "No published catalogue items for this brand yet." to "اس برانڈ کے لیے ابھی کوئی شائع شدہ پروڈکٹ موجود نہیں۔"
        )
        "العربية" -> mapOf(
            "Univance update available" to "تحديث Univance متاح", "Update now" to "حدّث الآن", "Later" to "لاحقاً",
            "A world of services, all in one place" to "عالم من الخدمات في مكان واحد", "VIEW ALL" to "عرض الكل", "We're here whenever you need us" to "نحن هنا لمساعدتك",
            "Start a travel request" to "ابدأ طلب سفر", "Ticket requests are available to upgraded accounts." to "طلبات التذاكر متاحة للحسابات المطوّرة فقط.", "Global opportunities are available to upgraded accounts." to "الفرص العالمية متاحة للحسابات المطوّرة فقط.",
            "Watch via authorized provider" to "شاهد عبر مزوّد معتمد", "Sign in to participate" to "سجّل الدخول للمشاركة", "Join activity" to "انضم إلى النشاط",
            "Travel request" to "طلب سفر", "Submit an enquiry. This does not issue or confirm a ticket." to "هذا استفسار فقط ولا يصدر تذكرة أو يؤكدها.",
            "Ticket requests are currently reserved for upgraded accounts. No advance payment is collected here." to "طلبات التذاكر متاحة حالياً للحسابات المطوّرة فقط. لا يتم تحصيل دفعة مقدّمة هنا.",
            "Discover" to "اكتشف", "Search services and experiences" to "ابحث عن الخدمات والتجارب", "Secure sign-in powered by Firebase Authentication." to "تسجيل دخول آمن بواسطة Firebase Authentication.",
            "Unlock more Univance experiences" to "اكتشف المزيد من تجارب Univance", "Sign in to add optional profile details." to "سجّل الدخول لإضافة تفاصيل اختيارية للملف الشخصي.",
            "Text size" to "حجم النص", "Your account session is protected by Firebase Authentication. Upgrade access is granted only by Univance administration." to "جلستك محمية بواسطة Firebase Authentication. تمنح إدارة Univance صلاحية الترقية فقط.",
            "Optional analytics & crash diagnostics" to "تحليلات وتشخيص الأعطال الاختيارية", "Optional aggregate metrics and crash reports. Disabled by default; no messages or personal content are collected." to "المقاييس المجمّعة وتقارير الأعطال اختيارية ومعطّلة افتراضياً؛ لا تُجمع الرسائل أو البيانات الشخصية.",
            "Your requests and updates will appear here." to "ستظهر طلباتك وتحديثاتك هنا.", "Send a message to the Univance support team. Your request receives a tracking reference." to "أرسل رسالة إلى دعم Univance وستحصل على رقم مرجعي للمتابعة.",
            "Sign in with Google to create and track a support request." to "سجّل الدخول باستخدام Google لإنشاء طلب دعم ومتابعته.",
            "Sign in to view your notifications." to "سجّل الدخول لعرض الإشعارات.", "Travel requests and support history" to "طلبات السفر وسجل الدعم",
            "Sign in to view your request history." to "سجّل الدخول لعرض سجل طلباتك.", "Sign in to view this support conversation." to "سجّل الدخول لعرض محادثة الدعم.",
            "Write a reply…" to "اكتب رداً…", "Status" to "الحالة", "Support request created" to "تم إنشاء طلب الدعم", "Open attachment" to "فتح المرفق", "This support request is closed." to "طلب الدعم هذا مغلق.",
            "Officially configured brand catalogue" to "كتالوج العلامات التجارية المعتمد", "No published catalogue items for this brand yet." to "لا توجد منتجات منشورة لهذه العلامة التجارية بعد."
        )
        "Español" -> mapOf(
            "Univance update available" to "Actualización de Univance disponible", "Update now" to "Actualizar ahora", "Later" to "Más tarde",
            "A world of services, all in one place" to "Un mundo de servicios en un solo lugar", "VIEW ALL" to "VER TODO", "We're here whenever you need us" to "Estamos aquí cuando nos necesites",
            "Start a travel request" to "Iniciar solicitud de viaje", "Ticket requests are available to upgraded accounts." to "Las solicitudes de billetes están disponibles para cuentas mejoradas.", "Global opportunities are available to upgraded accounts." to "Las oportunidades globales están disponibles para cuentas mejoradas.",
            "Watch via authorized provider" to "Ver mediante proveedor autorizado", "Sign in to participate" to "Inicia sesión para participar", "Join activity" to "Unirse a la actividad",
            "Travel request" to "Solicitud de viaje", "Submit an enquiry. This does not issue or confirm a ticket." to "Envía una consulta; no emite ni confirma un billete.",
            "Ticket requests are currently reserved for upgraded accounts. No advance payment is collected here." to "Las solicitudes de billetes son solo para cuentas mejoradas. No se cobra ningún anticipo.",
            "Discover" to "Descubrir", "Search services and experiences" to "Buscar servicios y experiencias", "Secure sign-in powered by Firebase Authentication." to "Inicio de sesión seguro con Firebase Authentication.",
            "Unlock more Univance experiences" to "Descubre más experiencias de Univance", "Sign in to add optional profile details." to "Inicia sesión para añadir datos opcionales al perfil.",
            "Text size" to "Tamaño del texto", "Your account session is protected by Firebase Authentication. Upgrade access is granted only by Univance administration." to "Tu sesión está protegida por Firebase Authentication. Solo la administración de Univance concede mejoras.",
            "Optional analytics & crash diagnostics" to "Analítica y diagnóstico opcionales", "Optional aggregate metrics and crash reports. Disabled by default; no messages or personal content are collected." to "Las métricas agregadas y los informes de fallos son opcionales y están desactivados; no se recopilan mensajes ni contenido personal.",
            "Your requests and updates will appear here." to "Tus solicitudes y actualizaciones aparecerán aquí.", "Send a message to the Univance support team. Your request receives a tracking reference." to "Envía un mensaje al equipo de soporte de Univance y recibirás una referencia de seguimiento.",
            "Sign in with Google to create and track a support request." to "Inicia sesión con Google para crear y seguir una solicitud de soporte.",
            "Sign in to view your notifications." to "Inicia sesión para ver tus notificaciones.", "Travel requests and support history" to "Solicitudes de viaje e historial de soporte",
            "Sign in to view your request history." to "Inicia sesión para ver el historial de solicitudes.", "Sign in to view this support conversation." to "Inicia sesión para ver esta conversación de soporte.",
            "Write a reply…" to "Escribe una respuesta…", "Status" to "Estado", "Support request created" to "Solicitud de soporte creada", "Open attachment" to "Abrir archivo adjunto", "This support request is closed." to "Esta solicitud de soporte está cerrada.",
            "Officially configured brand catalogue" to "Catálogo de marcas configurado", "No published catalogue items for this brand yet." to "Aún no hay productos publicados para esta marca."
        )
        "中文" -> mapOf(
            "Univance update available" to "Univance 有可用更新", "Update now" to "立即更新", "Later" to "稍后",
            "A world of services, all in one place" to "多种服务，一站尽享", "VIEW ALL" to "查看全部", "We're here whenever you need us" to "我们随时为你提供帮助",
            "Start a travel request" to "开始旅行申请", "Ticket requests are available to upgraded accounts." to "升级账户可提交车票申请。", "Global opportunities are available to upgraded accounts." to "全球机会仅对升级账户开放。",
            "Watch via authorized provider" to "通过授权服务商观看", "Sign in to participate" to "登录后参与", "Join activity" to "参加活动",
            "Travel request" to "旅行申请", "Submit an enquiry. This does not issue or confirm a ticket." to "此操作仅提交咨询，不代表出票或确认车票。",
            "Ticket requests are currently reserved for upgraded accounts. No advance payment is collected here." to "目前仅升级账户可提交车票申请，此处不收取预付款。",
            "Discover" to "探索", "Search services and experiences" to "搜索服务与体验", "Secure sign-in powered by Firebase Authentication." to "由 Firebase Authentication 提供安全登录。",
            "Unlock more Univance experiences" to "解锁更多 Univance 体验", "Sign in to add optional profile details." to "登录后可添加个人资料信息。",
            "Text size" to "文字大小", "Your account session is protected by Firebase Authentication. Upgrade access is granted only by Univance administration." to "账户会话受 Firebase Authentication 保护，升级权限仅由 Univance 管理员授予。",
            "Optional analytics & crash diagnostics" to "可选分析与崩溃诊断", "Optional aggregate metrics and crash reports. Disabled by default; no messages or personal content are collected." to "汇总指标和崩溃报告为可选功能，默认关闭；不会收集消息或个人内容。",
            "Your requests and updates will appear here." to "你的申请和更新将显示在这里。", "Send a message to the Univance support team. Your request receives a tracking reference." to "向 Univance 支持团队发送消息，你将获得跟踪编号。",
            "Sign in with Google to create and track a support request." to "使用 Google 登录以创建和跟踪支持请求。",
            "Sign in to view your notifications." to "登录后查看通知。", "Travel requests and support history" to "旅行申请与支持记录",
            "Sign in to view your request history." to "登录后查看申请记录。", "Sign in to view this support conversation." to "登录后查看此支持对话。",
            "Write a reply…" to "输入回复…", "Status" to "状态", "Support request created" to "支持请求已创建", "Open attachment" to "打开附件", "This support request is closed." to "此支持请求已关闭。",
            "Officially configured brand catalogue" to "已配置的品牌目录", "No published catalogue items for this brand yet." to "此品牌暂无已发布商品。"
        )
        "हिन्दी" -> mapOf(
            "Univance update available" to "Univance का अपडेट उपलब्ध है", "Update now" to "अभी अपडेट करें", "Later" to "बाद में",
            "A world of services, all in one place" to "एक ही जगह पर कई सेवाएँ", "VIEW ALL" to "सभी देखें", "We're here whenever you need us" to "ज़रूरत पड़ने पर हम यहाँ हैं",
            "Start a travel request" to "यात्रा अनुरोध शुरू करें", "Ticket requests are available to upgraded accounts." to "टिकट अनुरोध अपग्रेड किए गए खातों के लिए उपलब्ध हैं।", "Global opportunities are available to upgraded accounts." to "वैश्विक अवसर केवल अपग्रेड खातों के लिए उपलब्ध हैं।",
            "Watch via authorized provider" to "अधिकृत प्रदाता के माध्यम से देखें", "Sign in to participate" to "भाग लेने के लिए साइन इन करें", "Join activity" to "गतिविधि में शामिल हों",
            "Travel request" to "यात्रा अनुरोध", "Submit an enquiry. This does not issue or confirm a ticket." to "यह केवल पूछताछ है; इससे टिकट जारी या पुष्टि नहीं होता।",
            "Ticket requests are currently reserved for upgraded accounts. No advance payment is collected here." to "अभी टिकट अनुरोध केवल अपग्रेड खातों के लिए हैं। यहाँ अग्रिम भुगतान नहीं लिया जाता।",
            "Discover" to "खोजें", "Search services and experiences" to "सेवाएँ और अनुभव खोजें", "Secure sign-in powered by Firebase Authentication." to "Firebase Authentication द्वारा सुरक्षित साइन-इन।",
            "Unlock more Univance experiences" to "Univance के और अनुभव खोलें", "Sign in to add optional profile details." to "वैकल्पिक प्रोफ़ाइल विवरण जोड़ने के लिए साइन इन करें।",
            "Text size" to "टेक्स्ट का आकार", "Your account session is protected by Firebase Authentication. Upgrade access is granted only by Univance administration." to "आपका खाता Firebase Authentication से सुरक्षित है। अपग्रेड पहुँच केवल Univance प्रशासन देता है।",
            "Optional analytics & crash diagnostics" to "वैकल्पिक एनालिटिक्स और क्रैश रिपोर्ट", "Optional aggregate metrics and crash reports. Disabled by default; no messages or personal content are collected." to "सामूहिक आँकड़े और क्रैश रिपोर्ट वैकल्पिक हैं और डिफ़ॉल्ट रूप से बंद हैं; संदेश या निजी सामग्री एकत्र नहीं होती।",
            "Your requests and updates will appear here." to "आपके अनुरोध और अपडेट यहाँ दिखाई देंगे।", "Send a message to the Univance support team. Your request receives a tracking reference." to "Univance सहायता टीम को संदेश भेजें; आपको ट्रैकिंग संदर्भ मिलेगा।",
            "Sign in with Google to create and track a support request." to "सहायता अनुरोध बनाने और ट्रैक करने के लिए Google से साइन इन करें।",
            "Sign in to view your notifications." to "सूचनाएँ देखने के लिए साइन इन करें।", "Travel requests and support history" to "यात्रा अनुरोध और सहायता इतिहास",
            "Sign in to view your request history." to "अनुरोध इतिहास देखने के लिए साइन इन करें।", "Sign in to view this support conversation." to "यह सहायता बातचीत देखने के लिए साइन इन करें।",
            "Write a reply…" to "जवाब लिखें…", "Status" to "स्थिति", "Support request created" to "सहायता अनुरोध बनाया गया", "Open attachment" to "अटैचमेंट खोलें", "This support request is closed." to "यह सहायता अनुरोध बंद है।",
            "Officially configured brand catalogue" to "कॉन्फ़िगर किया गया ब्रांड कैटलॉग", "No published catalogue items for this brand yet." to "इस ब्रांड के लिए अभी कोई प्रकाशित उत्पाद नहीं है।"
        )
        else -> emptyMap()
    }
    val featureLabels = when (language) {
        "اردو" -> mapOf(
            "Live Streaming" to "لائیو اسٹریمنگ", "Book Your Tickets" to "اپنے ٹکٹ بک کریں", "Discover Your World" to "اپنی دنیا دریافت کریں",
            "Marketplace" to "عالمی مارکیٹ", "Daily Activities" to "روزانہ سرگرمیاں", "Promotions" to "پروموشنز",
            "Help & Support" to "مدد اور معاونت", "Upgrade Your Account" to "اپنا اکاؤنٹ اپ گریڈ کریں",
            "Watch • Sports • Shows" to "دیکھیں • کھیل • شوز", "Travel across Pakistan" to "پاکستان بھر میں سفر",
            "Explore global opportunities" to "عالمی مواقع دریافت کریں", "Discover global brands" to "عالمی برانڈز دریافت کریں",
            "Tasks and participation" to "کام اور شرکت", "Selected offers & updates" to "منتخب آفرز اور اپ ڈیٹس", "Explore opportunity" to "موقع دیکھیں", "View offer" to "آفر دیکھیں",
            "Authorized watch-only streams appear when licensed partners are configured." to "لائسنس یافتہ پارٹنرز کی دستیابی پر مجاز اسٹریمز دکھائی جائیں گی۔",
            "Submit a Pakistan intercity travel enquiry. The operations team confirms availability and fare." to "پاکستان کے شہروں کے درمیان سفر کی درخواست دیں؛ آپریشنز ٹیم دستیابی اور کرایے کی تصدیق کرے گی۔",
            "Explore global opportunities. Earnings are not guaranteed; rewards are not enabled." to "عالمی مواقع دریافت کریں۔ آمدنی کی ضمانت نہیں اور انعامات ابھی فعال نہیں ہیں۔",
            "Browse global brands. Products appear when catalogues and availability are configured." to "عالمی برانڈز دیکھیں؛ مصنوعات کی فہرست اور دستیابی ترتیب دینے پر دکھائی جائیں گی۔",
            "Join activities. No rewards are issued until a published policy is active." to "سرگرمیوں میں شامل ہوں؛ پالیسی نافذ ہونے تک انعامات نہیں دیے جائیں گے۔",
            "Only verified promotions within their active dates are shown." to "صرف تصدیق شدہ پروموشنز مؤثر تاریخوں کے دوران دکھائی جائیں گی۔",
            "Create a support request, track its reference and chat with the support team." to "سپورٹ درخواست بنائیں، حوالہ نمبر سے پیش رفت دیکھیں اور ٹیم سے گفتگو کریں۔",
            "Upgrade options will be announced by Univance. No payment is requested now." to "اپ گریڈ کے طریقے Univance اعلان کرے گا۔ فی الحال ادائیگی طلب نہیں کی جاتی۔"
        )
        "العربية" -> mapOf(
            "Live Streaming" to "البث المباشر", "Book Your Tickets" to "احجز تذاكرك", "Discover Your World" to "اكتشف عالمك",
            "Marketplace" to "السوق", "Daily Activities" to "الأنشطة اليومية", "Promotions" to "العروض",
            "Help & Support" to "المساعدة والدعم", "Upgrade Your Account" to "ترقية حسابك",
            "Watch • Sports • Shows" to "مشاهدة • رياضة • عروض", "Travel across Pakistan" to "السفر في باكستان",
            "Explore global opportunities" to "اكتشف الفرص العالمية", "Discover global brands" to "اكتشف العلامات التجارية العالمية",
            "Tasks and participation" to "المهام والمشاركة", "Selected offers & updates" to "عروض وتحديثات مختارة", "Explore opportunity" to "استكشف الفرصة", "View offer" to "عرض العرض",
            "Authorized watch-only streams appear when licensed partners are configured." to "ستظهر البثوث المصرّح بها عند إعداد الشركاء المرخّصين.",
            "Submit a Pakistan intercity travel enquiry. The operations team confirms availability and fare." to "أرسل استفسار سفر بين مدن باكستان؛ يؤكد فريق العمليات التوفر والأجرة.",
            "Explore global opportunities. Earnings are not guaranteed; rewards are not enabled." to "اكتشف الفرص العالمية. لا توجد ضمانات للأرباح ولم تُفعّل المكافآت.",
            "Browse global brands. Products appear when catalogues and availability are configured." to "تصفّح العلامات العالمية؛ ستظهر المنتجات عند إعداد الكتالوج والتوفر.",
            "Join activities. No rewards are issued until a published policy is active." to "شارك في الأنشطة؛ لن تُمنح مكافآت قبل تفعيل سياسة معلنة.",
            "Only verified promotions within their active dates are shown." to "تظهر العروض الموثقة خلال فترة صلاحيتها فقط.",
            "Create a support request, track its reference and chat with the support team." to "أنشئ طلب دعم وتابع رقمه المرجعي وتواصل مع فريق الدعم.",
            "Upgrade options will be announced by Univance. No payment is requested now." to "ستعلن Univance خيارات الترقية؛ لا يُطلب أي دفع حالياً."
        )
        "Español" -> mapOf(
            "Live Streaming" to "Transmisión en directo", "Book Your Tickets" to "Reserva tus billetes", "Discover Your World" to "Descubre tu mundo",
            "Marketplace" to "Mercado", "Daily Activities" to "Actividades diarias", "Promotions" to "Promociones",
            "Help & Support" to "Ayuda y soporte", "Upgrade Your Account" to "Mejorar tu cuenta",
            "Watch • Sports • Shows" to "Ver • Deportes • Programas", "Travel across Pakistan" to "Viaja por Pakistán",
            "Explore global opportunities" to "Explora oportunidades globales", "Discover global brands" to "Descubre marcas globales",
            "Tasks and participation" to "Tareas y participación", "Selected offers & updates" to "Ofertas y novedades seleccionadas", "Explore opportunity" to "Explorar oportunidad", "View offer" to "Ver oferta",
            "Authorized watch-only streams appear when licensed partners are configured." to "Los directos autorizados aparecerán cuando haya socios con licencia.",
            "Submit a Pakistan intercity travel enquiry. The operations team confirms availability and fare." to "Envía una consulta de viaje entre ciudades de Pakistán; el equipo confirmará disponibilidad y tarifa.",
            "Explore global opportunities. Earnings are not guaranteed; rewards are not enabled." to "Explora oportunidades globales. No se garantizan ingresos y las recompensas aún no están activas.",
            "Browse global brands. Products appear when catalogues and availability are configured." to "Explora marcas globales. Los productos aparecerán cuando haya catálogos y disponibilidad.",
            "Join activities. No rewards are issued until a published policy is active." to "Participa en actividades. No habrá recompensas hasta que exista una política publicada.",
            "Only verified promotions within their active dates are shown." to "Solo se muestran promociones verificadas durante sus fechas de vigencia.",
            "Create a support request, track its reference and chat with the support team." to "Crea una solicitud de soporte, sigue su referencia y conversa con el equipo.",
            "Upgrade options will be announced by Univance. No payment is requested now." to "Univance anunciará las opciones de mejora. Por ahora no se solicita ningún pago."
        )
        "中文" -> mapOf(
            "Live Streaming" to "直播", "Book Your Tickets" to "预订车票", "Discover Your World" to "探索你的世界",
            "Marketplace" to "全球市场", "Daily Activities" to "每日活动", "Promotions" to "优惠活动",
            "Help & Support" to "帮助与支持", "Upgrade Your Account" to "升级账户",
            "Watch • Sports • Shows" to "观看 • 体育 • 节目", "Travel across Pakistan" to "畅游巴基斯坦",
            "Explore global opportunities" to "探索全球机会", "Discover global brands" to "发现全球品牌",
            "Tasks and participation" to "任务与参与", "Selected offers & updates" to "精选优惠与更新", "Explore opportunity" to "查看机会", "View offer" to "查看优惠",
            "Authorized watch-only streams appear when licensed partners are configured." to "配置获得许可的合作伙伴后，将显示授权观看直播。",
            "Submit a Pakistan intercity travel enquiry. The operations team confirms availability and fare." to "提交巴基斯坦城际出行咨询，运营团队将确认班次和票价。",
            "Explore global opportunities. Earnings are not guaranteed; rewards are not enabled." to "探索全球机会。收入不作保证，奖励功能尚未启用。",
            "Browse global brands. Products appear when catalogues and availability are configured." to "浏览全球品牌；配置商品目录和库存后将显示产品。",
            "Join activities. No rewards are issued until a published policy is active." to "参与活动；正式奖励政策启用前不会发放奖励。",
            "Only verified promotions within their active dates are shown." to "仅显示有效日期内经过验证的促销活动。",
            "Create a support request, track its reference and chat with the support team." to "创建支持请求，跟踪编号并与支持团队交流。",
            "Upgrade options will be announced by Univance. No payment is requested now." to "Univance 将公布升级选项，目前不会要求付款。"
        )
        "हिन्दी" -> mapOf(
            "Live Streaming" to "लाइव स्ट्रीमिंग", "Book Your Tickets" to "अपने टिकट बुक करें", "Discover Your World" to "अपनी दुनिया खोजें",
            "Marketplace" to "वैश्विक बाज़ार", "Daily Activities" to "दैनिक गतिविधियाँ", "Promotions" to "प्रमोशन",
            "Help & Support" to "सहायता और समर्थन", "Upgrade Your Account" to "अपना खाता अपग्रेड करें",
            "Watch • Sports • Shows" to "देखें • खेल • शो", "Travel across Pakistan" to "पाकिस्तान भर में यात्रा",
            "Explore global opportunities" to "वैश्विक अवसर खोजें", "Discover global brands" to "वैश्विक ब्रांड खोजें",
            "Tasks and participation" to "कार्य और भागीदारी", "Selected offers & updates" to "चुनिंदा ऑफ़र और अपडेट", "Explore opportunity" to "अवसर देखें", "View offer" to "ऑफ़र देखें",
            "Authorized watch-only streams appear when licensed partners are configured." to "लाइसेंस प्राप्त साझेदार जुड़ने पर अधिकृत लाइव स्ट्रीम दिखाई जाएँगी।",
            "Submit a Pakistan intercity travel enquiry. The operations team confirms availability and fare." to "पाकिस्तान के शहरों के बीच यात्रा पूछताछ भेजें; संचालन टीम उपलब्धता और किराया बताएगी।",
            "Explore global opportunities. Earnings are not guaranteed; rewards are not enabled." to "वैश्विक अवसर खोजें। कमाई की गारंटी नहीं है और इनाम अभी सक्रिय नहीं हैं।",
            "Browse global brands. Products appear when catalogues and availability are configured." to "वैश्विक ब्रांड देखें। कैटलॉग और उपलब्धता तय होने पर उत्पाद दिखेंगे।",
            "Join activities. No rewards are issued until a published policy is active." to "गतिविधियों में शामिल हों। घोषित नीति लागू होने तक कोई इनाम नहीं मिलेगा।",
            "Only verified promotions within their active dates are shown." to "केवल मान्य तारीखों के दौरान सत्यापित ऑफ़र दिखाए जाते हैं।",
            "Create a support request, track its reference and chat with the support team." to "सहायता अनुरोध बनाएँ, संदर्भ से ट्रैक करें और टीम से बात करें।",
            "Upgrade options will be announced by Univance. No payment is requested now." to "Univance अपग्रेड विकल्प घोषित करेगा। अभी कोई भुगतान नहीं माँगा जाता।"
        )
        else -> emptyMap()
    }
    val dynamicLabels = when (language) {
        "اردو" -> mapOf(
            "Daily activity" to "روزانہ سرگرمی", "Support request" to "سپورٹ درخواست", "You" to "آپ", "Your travel requests and support tickets will appear here." to "آپ کی سفری درخواستیں اور سپورٹ ٹکٹ یہاں دکھائی دیں گے۔", "Back" to "واپس", "Send" to "بھیجیں", "Upgrade required" to "اپ گریڈ درکار", "Version" to "ورژن", "Univance Support" to "Univance سپورٹ",
            "You're participating." to "آپ سرگرمی میں شامل ہو چکے ہیں۔", "You've already joined this activity." to "آپ پہلے ہی اس سرگرمی میں شامل ہیں۔",
            "You're all caught up" to "آپ کی تمام اطلاعات دیکھی جا چکی ہیں", "New Univance updates will appear here." to "Univance کی نئی اپ ڈیٹس یہاں دکھائی دیں گی۔"
        )
        "العربية" -> mapOf(
            "Daily activity" to "نشاط يومي", "Support request" to "طلب دعم", "You" to "أنت", "Your travel requests and support tickets will appear here." to "ستظهر طلبات السفر وتذاكر الدعم هنا.", "Back" to "رجوع", "Send" to "إرسال", "Upgrade required" to "الترقية مطلوبة", "Version" to "الإصدار", "Univance Support" to "دعم Univance",
            "You're participating." to "أنت مشارك في النشاط.", "You've already joined this activity." to "لقد انضممت إلى هذا النشاط بالفعل.",
            "You're all caught up" to "لقد اطلعت على جميع الإشعارات", "New Univance updates will appear here." to "ستظهر تحديثات Univance الجديدة هنا."
        )
        "Español" -> mapOf(
            "Daily activity" to "Actividad diaria", "Support request" to "Solicitud de soporte", "You" to "Tú", "Your travel requests and support tickets will appear here." to "Tus solicitudes de viaje y tickets de soporte aparecerán aquí.", "Back" to "Volver", "Send" to "Enviar", "Upgrade required" to "Se requiere una mejora", "Version" to "Versión", "Univance Support" to "Soporte de Univance",
            "You're participating." to "Ya estás participando.", "You've already joined this activity." to "Ya te has unido a esta actividad.",
            "You're all caught up" to "Estás al día", "New Univance updates will appear here." to "Las nuevas actualizaciones de Univance aparecerán aquí."
        )
        "中文" -> mapOf(
            "Daily activity" to "每日活动", "Support request" to "支持请求", "You" to "你", "Your travel requests and support tickets will appear here." to "你的出行申请和支持工单会显示在这里。", "Back" to "返回", "Send" to "发送", "Upgrade required" to "需要升级", "Version" to "版本", "Univance Support" to "Univance 支持",
            "You're participating." to "你已参与此活动。", "You've already joined this activity." to "你已经参加了此活动。",
            "You're all caught up" to "你已查看所有通知", "New Univance updates will appear here." to "Univance 的最新动态会显示在这里。"
        )
        "हिन्दी" -> mapOf(
            "Daily activity" to "दैनिक गतिविधि", "Support request" to "सहायता अनुरोध", "You" to "आप", "Your travel requests and support tickets will appear here." to "आपके यात्रा अनुरोध और सहायता टिकट यहाँ दिखाई देंगे।", "Back" to "वापस", "Send" to "भेजें", "Upgrade required" to "अपग्रेड आवश्यक", "Version" to "संस्करण", "Univance Support" to "Univance सहायता",
            "You're participating." to "आप इस गतिविधि में भाग ले रहे हैं।", "You've already joined this activity." to "आप पहले ही इस गतिविधि में शामिल हो चुके हैं।",
            "You're all caught up" to "आपने सभी सूचनाएँ देख ली हैं", "New Univance updates will appear here." to "Univance के नए अपडेट यहाँ दिखाई देंगे।"
        )
        else -> emptyMap()
    }
    val statusLabels = when (language) {
        "اردو" -> mapOf("open" to "کھلا", "in progress" to "جاری ہے", "closed" to "بند", "pending" to "زیرِ التوا", "confirmed" to "تصدیق شدہ", "rejected" to "مسترد", "completed" to "مکمل", "cancelled" to "منسوخ")
        "العربية" -> mapOf("open" to "مفتوح", "in progress" to "قيد التنفيذ", "closed" to "مغلق", "pending" to "قيد الانتظار", "confirmed" to "مؤكد", "rejected" to "مرفوض", "completed" to "مكتمل", "cancelled" to "ملغي")
        "Español" -> mapOf("open" to "Abierto", "in progress" to "En curso", "closed" to "Cerrado", "pending" to "Pendiente", "confirmed" to "Confirmado", "rejected" to "Rechazado", "completed" to "Completado", "cancelled" to "Cancelado")
        "中文" -> mapOf("open" to "已开启", "in progress" to "处理中", "closed" to "已关闭", "pending" to "待处理", "confirmed" to "已确认", "rejected" to "已拒绝", "completed" to "已完成", "cancelled" to "已取消")
        "हिन्दी" -> mapOf("open" to "खुला", "in progress" to "जारी", "closed" to "बंद", "pending" to "लंबित", "confirmed" to "पुष्टि की गई", "rejected" to "अस्वीकृत", "completed" to "पूरा", "cancelled" to "रद्द")
        else -> emptyMap()
    }
    return dictionary[key] ?: extra[key] ?: common[key] ?: featureLabels[key] ?: dynamicLabels[key] ?: statusLabels[key] ?: key
}

@Composable
private fun UnivanceApp(initialPage: String, user: FirebaseUser?, upgraded: Boolean, updateInfo: UpdateInfo?, analyticsEnabled: Boolean, onAnalyticsChange: (Boolean) -> Unit, onDismissUpdate: () -> Unit, onGoogleSignIn: () -> Unit, onSignOut: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("univance_prefs", 0) }
    var page by remember(initialPage) { mutableStateOf(initialPage) }
    var language by remember { mutableStateOf(prefs.getString("language", "English") ?: "English") }
    var darkMode by remember { mutableStateOf(prefs.getBoolean("dark", true)) }
    var fontScale by remember { mutableStateOf(prefs.getFloat("font_scale", 1f)) }
    val baseDensity = LocalDensity.current
    var search by remember { mutableStateOf("") }
    var supportThreadId by remember { mutableStateOf("") }
    var selectedBrandId by remember { mutableStateOf("") }
    val openPage: (String) -> Unit = { target ->
        page = target
        if (analyticsEnabled && FirebaseApp.getApps(context).isNotEmpty()) {
            FirebaseAnalytics.getInstance(context).logEvent(FirebaseAnalytics.Event.SCREEN_VIEW, Bundle().apply {
                putString(FirebaseAnalytics.Param.SCREEN_NAME, target)
            })
            if (user != null) {
                val metricName = "screen_" + target.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
                FirebaseFunctions.getInstance().getHttpsCallable("recordUsageMetric").call(mapOf("eventName" to metricName))
            }
        }
    }
    LaunchedEffect(user?.uid) {
        if (user != null && initialPage == "Home") openPage("Home")
    }
    BackHandler(enabled = page != "Home") {
        when (page) {
            "Support Thread" -> openPage("Activity")
            "Brand Details" -> openPage("Marketplace")
            "Ticket Request" -> openPage("Book Your Tickets")
            else -> openPage("Home")
        }
    }
    val background = if (darkMode) midnight else Color(0xFFF3F6FC)
    val foreground = if (darkMode) ice else Color(0xFF14213A)
    val cardColor = if (darkMode) panel else Color.White
    MaterialTheme(colorScheme = if (darkMode) darkColorScheme(primary = cyan, background = midnight, surface = panel) else lightColorScheme(primary = Color(0xFF3157A6), background = background, surface = Color.White)) {
        CompositionLocalProvider(
            LocalLayoutDirection provides if (language == "اردو" || language == "العربية") LayoutDirection.Rtl else LayoutDirection.Ltr,
            LocalDensity provides Density(density = baseDensity.density, fontScale = baseDensity.fontScale * fontScale)
        ) {
        Scaffold(
            containerColor = background,
            bottomBar = {
                if (page != "Ticket Request") {
                    NavigationBar(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp).shadow(18.dp, RoundedCornerShape(24.dp)).clip(RoundedCornerShape(24.dp)),
                        containerColor = cardColor,
                        tonalElevation = 0.dp
                    ) {
                        listOf("Home", "Search", "Activity", "Profile").forEach { item ->
                            val selected = page == item
                            NavigationBarItem(
                                selected = selected,
                                onClick = { openPage(item) },
                                icon = {
                                    Icon(
                                        when (item) { "Search" -> Icons.Default.Search; "Activity" -> Icons.Default.History; "Profile" -> Icons.Default.Person; else -> Icons.Default.Home },
                                        contentDescription = item,
                                        modifier = Modifier.size(22.dp)
                                    )
                                },
                                label = { Text(copyFor(language, item), fontSize = 10.sp) },
                                colors = NavigationBarItemDefaults.colors(selectedIconColor = cyan, selectedTextColor = cyan, indicatorColor = if (darkMode) Color(0xFF233958) else Color(0xFFE3ECFF), unselectedIconColor = muted, unselectedTextColor = muted)
                            )
                        }
                    }
                }
            }
        ) { padding ->
            AnimatedContent(
                targetState = page,
                modifier = Modifier.fillMaxSize().pointerInput(page) {
                    val tabs = listOf("Home", "Search", "Activity", "Profile")
                    val index = tabs.indexOf(page)
                    var dragDistance = 0f
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { _, amount -> dragDistance += amount },
                        onDragEnd = {
                            if (index >= 0 && dragDistance < -85f) openPage(tabs[(index + 1).coerceAtMost(tabs.lastIndex)])
                            else if (index > 0 && dragDistance > 85f) openPage(tabs[index - 1])
                        }
                    )
                },
                transitionSpec = {
                    (fadeIn(tween(220)) + slideInHorizontally(tween(220)) { it / 14 }) togetherWith
                        (fadeOut(tween(160)) + slideOutHorizontally(tween(160)) { -it / 18 })
                },
                label = "univance-page-transition"
            ) { targetPage ->
            when (targetPage) {
                "Home" -> HomeScreen(
                    modifier = Modifier.padding(padding), language = language, darkMode = darkMode,
                    foreground = foreground, cardColor = cardColor, search = search,
                    onSearch = { search = it; openPage("Search") },
                    onOpen = openPage, onNotifications = { openPage("Notifications") }
                )
                "Profile" -> ProfileScreen(
                    Modifier.padding(padding), language, darkMode, fontScale, upgraded, foreground, cardColor, user, analyticsEnabled, onAnalyticsChange, onGoogleSignIn, onSignOut,
                    onLanguage = { language = it; prefs.edit().putString("language", it).apply(); if (user != null && FirebaseApp.getApps(context).isNotEmpty()) FirebaseFirestore.getInstance().collection("users").document(user.uid).update("language", it, "updatedAt", FieldValue.serverTimestamp()) },
                    onDark = { darkMode = it; prefs.edit().putBoolean("dark", it).apply() },
                    onFontScale = { fontScale = it; prefs.edit().putFloat("font_scale", it).apply() },
                    onOpen = openPage
                )
                "Search" -> SearchScreen(Modifier.padding(padding), language, foreground, cardColor, search, { search = it }, openPage)
                "Activity" -> HistoryScreen(Modifier.padding(padding), language, user, onGoogleSignIn, foreground, cardColor, { id -> supportThreadId = id; page = "Support Thread" })
                "Support Thread" -> SupportThreadScreen(Modifier.padding(padding), language, supportThreadId, user, foreground, cardColor, { page = "Activity" })
                "Notifications" -> NotificationsScreen(Modifier.padding(padding), language, user, onGoogleSignIn, foreground, cardColor, { page = "Home" })
                "Help & Support" -> SupportRequestScreen(Modifier.padding(padding), language, user, onGoogleSignIn, foreground, cardColor, { page = "Home" })
                "Ticket Request" -> TicketRequestScreen(Modifier.padding(padding), language, foreground, cardColor, upgraded, { page = "Home" })
                "Brand Details" -> BrandDetailsScreen(Modifier.padding(padding), selectedBrandId, language, foreground, cardColor, { page = "Marketplace" })
                else -> FeatureScreen(Modifier.padding(padding), targetPage, language, foreground, cardColor, upgraded, user, onGoogleSignIn, { id -> selectedBrandId = id; page = "Brand Details" }, { page = "Home" }, { page = "Ticket Request" })
            }
            }
        }
        }
        updateInfo?.let { update ->
            AlertDialog(
                onDismissRequest = { if (!update.forceUpdate) onDismissUpdate() },
                title = { Text(copyFor(language, "Univance update available")) },
                text = { Text(update.message + "\n\n" + copyFor(language, "Version") + ": " + update.versionName) },
                confirmButton = {
                    TextButton(onClick = {
                        if (update.updateUrl.startsWith("https://")) context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(update.updateUrl)))
                        if (!update.forceUpdate) onDismissUpdate()
                    }) { Text(copyFor(language, "Update now")) }
                },
                dismissButton = if (!update.forceUpdate) ({ TextButton(onClick = onDismissUpdate) { Text(copyFor(language, "Later")) } }) else null
            )
        }
    }
}

@Composable
private fun HomeScreen(
    modifier: Modifier, language: String, darkMode: Boolean, foreground: Color, cardColor: Color,
    search: String, onSearch: (String) -> Unit, onOpen: (String) -> Unit, onNotifications: () -> Unit
) {
    val context = LocalContext.current
    var activeAnnouncement by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        if (FirebaseApp.getApps(context).isNotEmpty()) {
            FirebaseFirestore.getInstance().collection("announcements").whereEqualTo("active", true).limit(1).get()
                .addOnSuccessListener { result -> activeAnnouncement = result.documents.firstOrNull()?.getString("text") }
        }
    }
    val transition = rememberInfiniteTransition(label = "hero")
    val pulse by transition.animateFloat(0.92f, 1.04f, infiniteRepeatable(tween(2400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse")
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(Brush.linearGradient(listOf(Color(0xFF5ED9E7), Color(0xFF8276FF)))), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Public, null, tint = Color.White, modifier = Modifier.size(26.dp))
                }
                Spacer(Modifier.width(11.dp))
                Column(Modifier.weight(1f)) {
                    Text("UNIVANCE", color = foreground, fontSize = 20.sp, fontWeight = FontWeight.Black, letterSpacing = 2.2.sp)
                    Text(copyFor(language, "Your world. Connected."), color = muted, fontSize = 10.sp, letterSpacing = 1.sp)
                }
                IconButton(onClick = onNotifications) {
                    Icon(Icons.Default.NotificationsNone, contentDescription = "Notifications", tint = foreground)
                }
            }
        }
        item {
            Box(
                Modifier.fillMaxWidth().height(232.dp).clip(RoundedCornerShape(28.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF142D52), Color(0xFF342A69), Color(0xFF17475B))))
                    .padding(20.dp)
            ) {
                Column(Modifier.align(Alignment.CenterStart).fillMaxWidth(0.66f)) {
                    Text("GLOBAL / 001", color = cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                    Spacer(Modifier.height(12.dp))
                    Text(copyFor(language, "Welcome to a wider world"), color = Color.White, fontSize = 25.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(9.dp))
                    Text(copyFor(language, "Explore experiences"), color = Color(0xFFC5D8F3), fontSize = 12.sp)
                    Spacer(Modifier.height(15.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clip(CircleShape).background(Color(0xFF72D9E8)).clickable { onOpen("Discover Your World") }.padding(horizontal = 14.dp, vertical = 9.dp)) {
                        Text(copyFor(language, "Discover more"), color = Color(0xFF082033), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(6.dp)); Icon(Icons.Default.ArrowForward, null, tint = Color(0xFF082033), modifier = Modifier.size(14.dp))
                    }
                }
                GlobeArtwork(Modifier.align(Alignment.CenterEnd).size(166.dp), pulse)
                Text("01 / 06", Modifier.align(Alignment.BottomEnd), color = Color(0xFFB4C9E8), fontSize = 9.sp, letterSpacing = 1.5.sp)
            }
        }
        if (!activeAnnouncement.isNullOrBlank()) item {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFF203A52)).padding(horizontal = 13.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Campaign, null, tint = cyan, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(9.dp))
                Text(activeAnnouncement ?: "", color = Color(0xFFDDEEFF), fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        item {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(cardColor).clickable { onOpen("Search") }.padding(horizontal = 15.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Search, null, tint = muted)
                Spacer(Modifier.width(10.dp))
                Text(copyFor(language, "Search Univance"), color = muted, fontSize = 13.sp)
                Spacer(Modifier.weight(1f)); Icon(Icons.Default.Tune, null, tint = muted, modifier = Modifier.size(18.dp))
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(copyFor(language, "Explore experiences"), color = foreground, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Text(copyFor(language, "A world of services, all in one place"), color = muted, fontSize = 11.sp)
                }
                Text(copyFor(language, "VIEW ALL"), color = cyan, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            }
        }
        items(featureList) { feature ->
            FeatureCard(feature, cardColor, foreground, language) { onOpen(feature.page) }
        }
        item {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cardColor).clickable { onOpen("Help & Support") }.padding(17.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(42.dp).clip(CircleShape).background(Color(0xFF203B55)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.SupportAgent, null, tint = cyan)
                }
                Spacer(Modifier.width(13.dp))
                Column(Modifier.weight(1f)) {
                    Text(copyFor(language, "Help & Support"), color = foreground, fontWeight = FontWeight.SemiBold)
                    Text(copyFor(language, "We're here whenever you need us"), color = muted, fontSize = 11.sp)
                }
                Icon(Icons.Default.ChevronRight, null, tint = muted)
            }
        }
        item { Text("UNIVANCE  •  YOUR WORLD, CONNECTED", color = muted, fontSize = 9.sp, letterSpacing = 1.3.sp, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) }
    }
}

@Composable
private fun GlobeArtwork(modifier: Modifier, pulse: Float) {
    Canvas(modifier) {
        val c = Offset(size.width / 2, size.height / 2)
        val radius = size.minDimension * 0.39f * pulse
        drawCircle(Brush.radialGradient(listOf(Color(0xFF8DEAF0).copy(alpha = .26f), Color(0xFF8C8CFF).copy(alpha = .04f), Color.Transparent), c, radius * 1.5f), radius * 1.5f, c)
        drawCircle(Color(0xFF83DDEB).copy(alpha = .8f), radius, c, style = Stroke(width = 1.4.dp.toPx()))
        drawOval(Color(0xFF9EABFF).copy(alpha = .65f), topLeft = Offset(c.x - radius * .48f, c.y - radius), size = androidx.compose.ui.geometry.Size(radius * .96f, radius * 2), style = Stroke(width = 1.dp.toPx()))
        drawOval(Color(0xFF9EABFF).copy(alpha = .55f), topLeft = Offset(c.x - radius, c.y - radius * .38f), size = androidx.compose.ui.geometry.Size(radius * 2, radius * .76f), style = Stroke(width = 1.dp.toPx()))
        val nodes = listOf(Offset(c.x - radius * .72f, c.y - radius * .32f), Offset(c.x + radius * .62f, c.y - radius * .62f), Offset(c.x + radius * .85f, c.y + radius * .28f), Offset(c.x - radius * .22f, c.y + radius * .78f))
        nodes.forEachIndexed { i, p ->
            drawLine(Color(0xFF70DCE8).copy(alpha = .65f), c, p, strokeWidth = 1.dp.toPx(), cap = StrokeCap.Round)
            drawCircle(Color(0xFF8DEAF0), 3.5.dp.toPx(), p)
        }
        drawCircle(Color.White, 3.dp.toPx(), c)
    }
}

@Composable
private fun FeatureCard(feature: Feature, cardColor: Color, foreground: Color, language: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(21.dp)).background(cardColor)
            .border(1.dp, feature.accent.copy(alpha = .14f), RoundedCornerShape(21.dp))
            .clickable(onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(50.dp).clip(RoundedCornerShape(16.dp)).background(feature.accent.copy(alpha = .13f)), contentAlignment = Alignment.Center) {
            Icon(feature.icon, contentDescription = copyFor(language, feature.title), tint = feature.accent, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(copyFor(language, feature.title), color = foreground, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Spacer(Modifier.height(3.dp))
            Text(copyFor(language, feature.subtitle), color = muted, fontSize = 11.sp)
        }
        if (feature.premium) Icon(Icons.Default.Lock, null, tint = Color(0xFFFFC875), modifier = Modifier.size(16.dp))
        else Icon(Icons.Default.ChevronRight, null, tint = muted)
    }
}

@Composable
private fun FeatureScreen(modifier: Modifier, page: String, language: String, foreground: Color, cardColor: Color, upgraded: Boolean, user: FirebaseUser?, onGoogleSignIn: () -> Unit, onBrandSelected: (String) -> Unit, back: () -> Unit, ticket: () -> Unit) {
    val context = LocalContext.current
    var listings by remember(page) { mutableStateOf<List<PublishedItem>>(emptyList()) }
    var loadingListings by remember(page) { mutableStateOf(false) }
    var participationMessage by remember(page) { mutableStateOf<String?>(null) }
    val source = when (page) {
        "Live Streaming" -> "liveDestinations"
        "Marketplace" -> "brands"
        "Promotions" -> "promotions"
        "Daily Activities" -> "activities"
        "Discover Your World" -> "opportunities"
        else -> null
    }
    LaunchedEffect(page, upgraded) {
        if (source != null && FirebaseApp.getApps(context).isNotEmpty() && (page != "Discover Your World" || upgraded)) {
            loadingListings = true
            val query = if (source == "brands") FirebaseFirestore.getInstance().collection(source).whereEqualTo("enabled", true)
                else FirebaseFirestore.getInstance().collection(source).whereEqualTo("status", "published")
            query.limit(30).get().addOnSuccessListener { result ->
                listings = result.documents.map { d -> PublishedItem(d.id, d.getString("title") ?: "Univance", d.getString("description") ?: "", d.getString("imageUrl") ?: "", d.getString("destinationUrl") ?: "", d.get("price")?.toString() ?: "", d.getString("currency") ?: "", d.getString("availability") ?: "", d.getString("startsAt") ?: "", d.getString("endsAt") ?: "") }.filter { page != "Promotions" || it.isCurrentlyAvailable() }
                loadingListings = false
            }.addOnFailureListener { loadingListings = false }
        }
    }
    val details = when (page) {
        "Live Streaming" -> "Authorized watch-only streams appear when licensed partners are configured."
        "Book Your Tickets" -> "Submit a Pakistan intercity travel enquiry. The operations team confirms availability and fare."
        "Discover Your World" -> "Explore global opportunities. Earnings are not guaranteed; rewards are not enabled."
        "Marketplace" -> "Browse global brands. Products appear when catalogues and availability are configured."
        "Daily Activities" -> "Join activities. No rewards are issued until a published policy is active."
        "Promotions" -> "Only verified promotions within their active dates are shown."
        "Help & Support" -> "Create a support request, track its reference and chat with the support team."
        "Upgrade Your Account" -> "Upgrade options will be announced by Univance. No payment is requested now."
        else -> copyFor(language, "A global experience is taking shape.")
    }
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back) { Icon(Icons.Default.ArrowBack, contentDescription = copyFor(language, "Back"), tint = foreground) }
            Text(copyFor(language, page), color = foreground, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(18.dp))
        Box(Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(26.dp)).background(Brush.linearGradient(listOf(Color(0xFF183D61), Color(0xFF48366E)))), contentAlignment = Alignment.Center) {
            Icon(when(page) {
                "Live Streaming" -> Icons.Default.PlayCircle
                "Book Your Tickets" -> Icons.Default.TravelExplore
                "Discover Your World" -> Icons.Default.Public
                "Marketplace" -> Icons.Default.Store
                "Daily Activities" -> Icons.Default.TaskAlt
                "Promotions" -> Icons.Default.LocalOffer
                "Upgrade Your Account" -> Icons.Default.WorkspacePremium
                else -> Icons.Default.SupportAgent
            }, null, tint = cyan, modifier = Modifier.size(68.dp))
        }
        Spacer(Modifier.height(22.dp))
        Text(copyFor(language, page), color = foreground, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(copyFor(language, details), color = muted, fontSize = 14.sp, lineHeight = 22.sp)
        Spacer(Modifier.height(20.dp))
        if (page == "Discover Your World" && !upgraded) {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(cardColor).padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Lock, contentDescription = copyFor(language, "Upgrade required"), tint = Color(0xFFFFC875)); Spacer(Modifier.width(10.dp)); Text(copyFor(language, "Global opportunities are available to upgraded accounts."), color = foreground, fontWeight = FontWeight.SemiBold)
            }
        } else if (page == "Book Your Tickets" && upgraded) {
            Button(onClick = ticket, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF68D6E4), contentColor = Color(0xFF071624))) {
                Text(copyFor(language, "Start a travel request"), fontWeight = FontWeight.Bold)
            }
        } else if (page == "Book Your Tickets") {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(cardColor).padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Lock, null, tint = Color(0xFFFFC875)); Spacer(Modifier.width(10.dp)); Text(copyFor(language, "Ticket requests are available to upgraded accounts."), color = foreground, fontWeight = FontWeight.SemiBold)
            }
        } else if (loadingListings) {
            CircularProgressIndicator(color = cyan)
        } else if (listings.isNotEmpty()) {
            participationMessage?.let { Text(it, color = Color(0xFF69D9A5), fontSize = 12.sp) }
            listings.forEach { item ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(17.dp)).background(cardColor).clickable(enabled = page == "Marketplace") { onBrandSelected(item.id) }.padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (item.imageUrl.startsWith("https://")) {
                        AsyncImage(model = item.imageUrl, contentDescription = item.title, modifier = Modifier.size(62.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
                    } else {
                        Box(Modifier.size(62.dp).clip(RoundedCornerShape(12.dp)).background(panel2), contentAlignment = Alignment.Center) { Icon(Icons.Default.Public, null, tint = cyan) }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(item.title, color = foreground, fontWeight = FontWeight.Bold)
                        if (item.description.isNotBlank()) Text(item.description, color = muted, fontSize = 11.sp, lineHeight = 16.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        if (page == "Live Streaming" && item.destinationUrl.startsWith("https://")) {
                            TextButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.destinationUrl))) }) { Text(copyFor(language, "Watch via authorized provider")) }
                        }
                        if (page == "Discover Your World" && item.destinationUrl.startsWith("https://")) {
                            TextButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.destinationUrl))) }) { Text(copyFor(language, "Explore opportunity")) }
                        }
                        if (page == "Promotions" && item.destinationUrl.startsWith("https://")) {
                            TextButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.destinationUrl))) }) { Text(copyFor(language, "View offer")) }
                        }
                        if (page == "Daily Activities") {
                            if (user == null) {
                                TextButton(onClick = onGoogleSignIn) { Text(copyFor(language, "Sign in to participate")) }
                            } else {
                                TextButton(onClick = {
                                    FirebaseFunctions.getInstance().getHttpsCallable("joinActivity").call(mapOf("activityId" to item.id))
                                        .addOnSuccessListener { result ->
                                            val response = result.getData() as? Map<*, *>
                                            participationMessage = if (response?.get("joined") == true) copyFor(language, "You're participating.") else copyFor(language, "You've already joined this activity.")
                                        }.addOnFailureListener { error ->
                                            Toast.makeText(context, error.localizedMessage ?: "Could not join activity", Toast.LENGTH_LONG).show()
                                        }
                                }) { Text(copyFor(language, "Join activity")) }
                            }
                        }
                    }
                }
            }
        } else {
            EmptyState(Icons.Default.AutoAwesome, copyFor(language, "Coming soon"), copyFor(language, details), foreground)
        }
    }
}

@Composable
private fun TicketRequestScreen(modifier: Modifier, language: String, foreground: Color, cardColor: Color, upgraded: Boolean, back: () -> Unit) {
    var from by remember { mutableStateOf("") }
    var to by remember { mutableStateOf("") }
    var date by remember { mutableStateOf("") }
    var passengers by remember { mutableStateOf("1") }
    var contact by remember { mutableStateOf("") }
    var pickup by remember { mutableStateOf(false) }
    var address by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var submitting by remember { mutableStateOf(false) }
    var confirmation by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { IconButton(onClick = back) { Icon(Icons.Default.ArrowBack, null, tint = foreground) }; Text(copyFor(language, "Travel request"), color = foreground, fontSize = 21.sp, fontWeight = FontWeight.Bold) }
        Text(copyFor(language, "Submit an enquiry. This does not issue or confirm a ticket."), color = muted, fontSize = 12.sp)
        Spacer(Modifier.height(18.dp))
        FormField(copyFor(language, "Departure city"), from, { from = it }, cardColor, foreground)
        FormField(copyFor(language, "Destination city"), to, { to = it }, cardColor, foreground)
        FormField(copyFor(language, "Travel date (YYYY-MM-DD)"), date, { date = it }, cardColor, foreground)
        FormField(copyFor(language, "Passengers (1–12)"), passengers, { passengers = it }, cardColor, foreground)
        FormField(copyFor(language, "Contact number or email"), contact, { contact = it }, cardColor, foreground)
        Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(checked = pickup, onCheckedChange = { pickup = it }); Text(copyFor(language, "I need home pickup"), color = foreground) }
        if (pickup) FormField(copyFor(language, "Pickup address"), address, { address = it }, cardColor, foreground)
        FormField(copyFor(language, "Additional notes (optional)"), notes, { notes = it }, cardColor, foreground)
        confirmation?.let { Text(it, color = Color(0xFF69D9A5), fontSize = 13.sp) }
        Spacer(Modifier.height(8.dp))
        Text(copyFor(language, "Ticket requests are currently reserved for upgraded accounts. No advance payment is collected here."), color = muted, fontSize = 12.sp, lineHeight = 18.sp)
        Spacer(Modifier.height(15.dp))
        Button(
            onClick = {
                submitting = true
                FirebaseFunctions.getInstance().getHttpsCallable("submitTicketRequest").call(mapOf(
                    "departureCity" to from, "destinationCity" to to, "travelDate" to date,
                    "passengers" to passengers.toIntOrNull(), "pickupRequired" to pickup,
                    "pickupAddress" to address, "contact" to contact, "notes" to notes
                )).addOnSuccessListener { task ->
                    val data = task.getData() as? Map<*, *>
                    confirmation = "Request submitted: " + (data?.get("reference") ?: "Reference pending")
                    submitting = false
                }.addOnFailureListener { error ->
                    Toast.makeText(context, error.localizedMessage ?: "Could not submit request", Toast.LENGTH_LONG).show()
                    submitting = false
                }
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = upgraded && !submitting && from.isNotBlank() && to.isNotBlank() && date.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) && contact.isNotBlank() && (!pickup || address.isNotBlank())
        ) { Text(if (submitting) "Submitting…" else copyFor(language, "Submit travel request")) }
    }
}

@Composable
private fun FormField(label: String, value: String, onValue: (String) -> Unit, cardColor: Color, foreground: Color) {
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Text(label, color = foreground, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        BasicTextField(value, onValue, Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).background(cardColor).padding(15.dp), singleLine = true, textStyle = androidx.compose.ui.text.TextStyle(color = foreground, fontSize = 14.sp), decorationBox = { inner -> if (value.isEmpty()) Text(label, color = muted, fontSize = 13.sp); inner() })
    }
}

@Composable
private fun SearchScreen(modifier: Modifier, language: String, foreground: Color, cardColor: Color, query: String, onQuery: (String) -> Unit, onOpen: (String) -> Unit) {
    val context = LocalContext.current
    val remoteItems = remember { mutableStateListOf<PublishedItem>() }
    LaunchedEffect(Unit) {
        if (FirebaseApp.getApps(context).isNotEmpty()) {
            listOf("brands", "catalog", "promotions", "activities", "liveDestinations", "opportunities").forEach { name ->
                val ref = FirebaseFirestore.getInstance().collection(name)
                val q = if (name == "brands") ref.whereEqualTo("enabled", true) else ref.whereEqualTo("status", "published")
                q.limit(40).get().addOnSuccessListener { result ->
                    result.documents.forEach { d ->
                        remoteItems.add(PublishedItem(d.id, d.getString("title") ?: "Univance", d.getString("description") ?: "", d.getString("imageUrl") ?: "", d.getString("destinationUrl") ?: "", d.get("price")?.toString() ?: "", d.getString("currency") ?: "", d.getString("availability") ?: "", d.getString("startsAt") ?: "", d.getString("endsAt") ?: ""))
                    }
                }
            }
        }
    }
    Column(modifier.fillMaxSize().padding(22.dp)) {
        Text(copyFor(language, "Discover"), color = foreground, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text(copyFor(language, "Search across Univance"), color = muted, fontSize = 12.sp)
        Spacer(Modifier.height(18.dp))
        BasicTextField(query, onQuery, Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(cardColor).padding(16.dp), singleLine = true, textStyle = androidx.compose.ui.text.TextStyle(color = foreground, fontSize = 14.sp), decorationBox = { inner -> if (query.isEmpty()) Text(copyFor(language, "Search services and experiences"), color = muted); inner() })
        Spacer(Modifier.height(18.dp))
        featureList.filter { query.isBlank() || it.title.contains(query, true) || it.subtitle.contains(query, true) || copyFor(language, it.title).contains(query, true) || copyFor(language, it.subtitle).contains(query, true) }.forEach { item ->
            FeatureCard(item, cardColor, foreground, language) { onOpen(item.page) }
            Spacer(Modifier.height(10.dp))
        }
        remoteItems.filter { it.isCurrentlyAvailable() && (query.isBlank() || it.title.contains(query, true) || it.description.contains(query, true)) }.forEach { item ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(cardColor).padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
                if (item.imageUrl.startsWith("https://")) AsyncImage(model = item.imageUrl, contentDescription = item.title, modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop)
                else Icon(Icons.Default.Public, null, tint = cyan, modifier = Modifier.size(48.dp))
                Spacer(Modifier.width(12.dp))
                Column { Text(item.title, color = foreground, fontWeight = FontWeight.Bold); Text(item.description, color = muted, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            }
            Spacer(Modifier.height(9.dp))
        }
    }
}

@Composable
private fun ProfileScreen(modifier: Modifier, language: String, darkMode: Boolean, fontScale: Float, upgraded: Boolean, foreground: Color, cardColor: Color, user: FirebaseUser?, analyticsEnabled: Boolean, onAnalyticsChange: (Boolean) -> Unit, onGoogleSignIn: () -> Unit, onSignOut: () -> Unit, onLanguage: (String) -> Unit, onDark: (Boolean) -> Unit, onFontScale: (Float) -> Unit, onOpen: (String) -> Unit) {
    var country by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var bio by remember { mutableStateOf("") }
    var savingProfile by remember { mutableStateOf(false) }
    val context = LocalContext.current
    LaunchedEffect(user?.uid, upgraded) {
        if (user != null && upgraded) FirebaseFirestore.getInstance().collection("users").document(user.uid).get().addOnSuccessListener { profile ->
            country = profile.getString("country") ?: ""
            phone = profile.getString("phone") ?: ""
            bio = profile.getString("bio") ?: ""
        }
    }
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp)) {
        Text(copyFor(language, "Your profile"), color = foreground, fontSize = 25.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cardColor).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(54.dp).clip(CircleShape).background(Brush.linearGradient(listOf(cyan, violet))), contentAlignment = Alignment.Center) { Icon(Icons.Default.Person, null, tint = Color.White, modifier = Modifier.size(30.dp)) }
            Spacer(Modifier.width(14.dp)); Column(Modifier.weight(1f)) {
                Text(user?.displayName ?: "Welcome to Univance", color = foreground, fontWeight = FontWeight.Bold)
                Text(user?.email ?: "Sign in to personalize your profile", color = muted, fontSize = 11.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
        if (user == null) {
            Button(onClick = onGoogleSignIn, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Login, null); Spacer(Modifier.width(8.dp)); Text(copyFor(language, "Continue with Google"))
            }
            Text(copyFor(language, "Secure sign-in powered by Firebase Authentication."), color = muted, fontSize = 10.sp)
        } else {
            OutlinedButton(onClick = onSignOut, modifier = Modifier.fillMaxWidth()) { Text(copyFor(language, "Sign out")) }
        }
        Spacer(Modifier.height(20.dp))
        Text(copyFor(language, "Upgrade Your Account"), color = foreground, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(cardColor).clickable { onOpen("Upgrade Your Account") }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.WorkspacePremium, null, tint = Color(0xFFFFC875)); Spacer(Modifier.width(12.dp)); Text(copyFor(language, "Unlock more Univance experiences"), color = foreground, modifier = Modifier.weight(1f)); Icon(Icons.Default.ChevronRight, null, tint = muted)
        }
        Spacer(Modifier.height(18.dp))
        if (user != null) {
            Text(copyFor(language, "Additional profile details"), color = foreground, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            FormField(copyFor(language, "Country"), country, { country = it }, cardColor, foreground)
            FormField(copyFor(language, "Phone (optional)"), phone, { phone = it }, cardColor, foreground)
            FormField(copyFor(language, "Short bio (optional)"), bio, { bio = it }, cardColor, foreground)
            Button(onClick = {
                savingProfile = true
                FirebaseFirestore.getInstance().collection("users").document(user.uid).update(
                    mapOf("country" to country, "phone" to phone, "bio" to bio, "updatedAt" to FieldValue.serverTimestamp())
                ).addOnSuccessListener { savingProfile = false; Toast.makeText(context, "Profile updated", Toast.LENGTH_SHORT).show() }
                    .addOnFailureListener { error -> savingProfile = false; Toast.makeText(context, error.localizedMessage ?: "Could not update profile", Toast.LENGTH_LONG).show() }
            }, modifier = Modifier.fillMaxWidth(), enabled = !savingProfile) { Text(if (savingProfile) "Saving…" else "Save profile details") }
        } else {
            Text(copyFor(language, "Sign in to add optional profile details."), color = muted, fontSize = 11.sp)
        }
        Spacer(Modifier.height(18.dp))
        Text(copyFor(language, "Language"), color = foreground, fontWeight = FontWeight.Bold)
        listOf("English", "اردو", "中文", "हिन्दी", "العربية", "Español").forEach { item ->
            Row(Modifier.fillMaxWidth().clickable { onLanguage(item) }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(item, color = foreground, modifier = Modifier.weight(1f)); if (language == item) Icon(Icons.Default.CheckCircle, null, tint = cyan)
            }
        }
        Divider(color = muted.copy(alpha = .25f))
        Row(Modifier.fillMaxWidth().padding(vertical = 15.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(copyFor(language, "Dark appearance"), color = foreground, modifier = Modifier.weight(1f)); Switch(checked = darkMode, onCheckedChange = onDark)
        }
        Spacer(Modifier.height(10.dp))
        Text(copyFor(language, "Text size"), color = foreground, fontWeight = FontWeight.SemiBold)
        Slider(value = fontScale, onValueChange = onFontScale, valueRange = 0.85f..1.3f, steps = 8)
        Text(if (fontScale > 1.12f) "Large text enabled" else "Adjust text size for comfortable reading", color = muted, fontSize = 10.sp)
        Text(copyFor(language, "Your account session is protected by Firebase Authentication. Upgrade access is granted only by Univance administration."), color = muted, fontSize = 11.sp, lineHeight = 17.sp)
        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(copyFor(language, "Optional analytics & crash diagnostics"), color = foreground, fontWeight = FontWeight.SemiBold)
                Text(copyFor(language, "Optional aggregate metrics and crash reports. Disabled by default; no messages or personal content are collected."), color = muted, fontSize = 10.sp, lineHeight = 15.sp)
            }
            Switch(checked = analyticsEnabled, onCheckedChange = onAnalyticsChange)
        }
    }
}

@Composable
private fun SimpleScreen(modifier: Modifier, page: String, language: String, foreground: Color, cardColor: Color) {
    Column(modifier.fillMaxSize().padding(22.dp)) {
        Text(if (page == "Activity") copyFor(language, "Your activity") else page, color = foreground, fontSize = 25.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        Text(copyFor(language, "No active items yet"), color = muted, fontSize = 14.sp)
        Spacer(Modifier.height(15.dp))
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(cardColor).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.History, null, tint = cyan); Spacer(Modifier.width(12.dp)); Text(copyFor(language, "Your requests and updates will appear here."), color = muted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun SupportRequestScreen(
    modifier: Modifier, language: String, user: FirebaseUser?, onGoogleSignIn: () -> Unit,
    foreground: Color, cardColor: Color, back: () -> Unit
) {
    var subject by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("General") }
    var description by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var reference by remember { mutableStateOf<String?>(null) }
    var attachmentUri by remember { mutableStateOf<Uri?>(null) }
    val context = LocalContext.current
    val attachmentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        attachmentUri = uri
    }
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back) { Icon(Icons.Default.ArrowBack, null, tint = foreground) }
            Text(copyFor(language, "Help & Support"), color = foreground, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        }
        Text(copyFor(language, "Send a message to the Univance support team. Your request receives a tracking reference."), color = muted, fontSize = 12.sp, lineHeight = 18.sp)
        Spacer(Modifier.height(18.dp))
        if (user == null) {
            Text(copyFor(language, "Sign in with Google to create and track a support request."), color = foreground)
            Spacer(Modifier.height(12.dp))
            Button(onClick = onGoogleSignIn, modifier = Modifier.fillMaxWidth()) { Text(copyFor(language, "Continue with Google")) }
        } else {
            FormField(copyFor(language, "Subject"), subject, { subject = it }, cardColor, foreground)
            Text(copyFor(language, "Category"), color = foreground, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            var expanded by remember { mutableStateOf(false) }
            Box {
                OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) { Text(category, color = foreground) }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    listOf("General", "Account", "Tickets", "Marketplace", "Technical issue", "Other").forEach { item ->
                        DropdownMenuItem(text = { Text(item) }, onClick = { category = item; expanded = false })
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = { attachmentPicker.launch(arrayOf("image/*", "application/pdf")) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.AttachFile, null); Spacer(Modifier.width(8.dp)); Text(attachmentUri?.lastPathSegment ?: copyFor(language, "Attach image or PDF (under 10 MB)"))
            }
            Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                Text(copyFor(language, "Describe your issue"), color = foreground, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                BasicTextField(description, { description = it }, Modifier.fillMaxWidth().heightIn(min = 120.dp).clip(RoundedCornerShape(13.dp)).background(cardColor).padding(15.dp), textStyle = androidx.compose.ui.text.TextStyle(color = foreground, fontSize = 14.sp), decorationBox = { inner -> if (description.isEmpty()) Text(copyFor(language, "How can we help?"), color = muted); inner() })
            }
            reference?.let { Text(copyFor(language, "Support request created") + ": $it", color = Color(0xFF69D9A5), fontWeight = FontWeight.Bold) }
            Button(
                onClick = {
                    sending = true
                    FirebaseFunctions.getInstance().getHttpsCallable("createSupportRequest").call(
                        mapOf("subject" to subject, "category" to category, "description" to description)
                    ).addOnSuccessListener { task ->
                        val data = task.getData() as? Map<*, *>
                        reference = data?.get("reference")?.toString() ?: "Created"
                        val ticketId = data?.get("ticketId")?.toString()
                        val messageId = data?.get("messageId")?.toString()
                        subject = ""; description = ""; sending = false
                        val picked = attachmentUri
                        if (picked != null && !ticketId.isNullOrBlank() && !messageId.isNullOrBlank()) {
                            val mime = context.contentResolver.getType(picked) ?: "application/octet-stream"
                            val path = "support/" + user.uid + "/" + UUID.randomUUID().toString()
                            val storageRef = FirebaseStorage.getInstance().reference.child(path)
                            storageRef.putFile(picked).addOnSuccessListener {
                                FirebaseFunctions.getInstance().getHttpsCallable("attachSupportFile").call(mapOf(
                                    "ticketId" to ticketId, "messageId" to messageId, "storagePath" to storageRef.path,
                                    "fileName" to (picked.lastPathSegment ?: "attachment"), "contentType" to mime
                                )).addOnSuccessListener { attachmentUri = null }
                                    .addOnFailureListener { attachError -> Toast.makeText(context, attachError.localizedMessage ?: "File uploaded but could not be attached", Toast.LENGTH_LONG).show() }
                            }.addOnFailureListener { uploadError ->
                                Toast.makeText(context, uploadError.localizedMessage ?: "Attachment upload failed", Toast.LENGTH_LONG).show()
                            }
                        }
                    }.addOnFailureListener { error ->
                        Toast.makeText(context, error.localizedMessage ?: "Could not create support request", Toast.LENGTH_LONG).show()
                        sending = false
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = !sending && subject.isNotBlank() && description.trim().length >= 10
            ) { Text(if (sending) "Sending…" else copyFor(language, "Create support request")) }
        }
    }
}

private data class UserNotice(val id: String, val title: String, val body: String, val read: Boolean, val attachmentPaths: List<String> = emptyList())

@Composable
private fun NotificationsScreen(
    modifier: Modifier, language: String, user: FirebaseUser?, onGoogleSignIn: () -> Unit,
    foreground: Color, cardColor: Color, back: () -> Unit
) {
    val notices = remember { mutableStateListOf<UserNotice>() }
    var loading by remember { mutableStateOf(false) }
    LaunchedEffect(user?.uid) {
        notices.clear()
        if (user != null) {
            loading = true
            FirebaseFirestore.getInstance().collection("notifications")
                .whereEqualTo("ownerUid", user.uid)
                .orderBy("createdAt", com.google.firebase.firestore.Query.Direction.DESCENDING)
                .limit(40).get()
                .addOnSuccessListener { result ->
                    notices.clear()
                    result.documents.forEach { doc ->
                        notices.add(UserNotice(doc.id, doc.getString("title") ?: "Univance update", doc.getString("body") ?: "", doc.getBoolean("read") == true))
                    }
                    loading = false
                }.addOnFailureListener { loading = false }
        }
    }
    Column(modifier.fillMaxSize().padding(22.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back) { Icon(Icons.Default.ArrowBack, null, tint = foreground) }
            Text(copyFor(language, "Notifications"), color = foreground, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        when {
            user == null -> {
                Text(copyFor(language, "Sign in to view your notifications."), color = muted)
                Button(onClick = onGoogleSignIn, modifier = Modifier.fillMaxWidth()) { Text(copyFor(language, "Continue with Google")) }
            }
            loading -> CircularProgressIndicator(color = cyan)
            notices.isEmpty() -> EmptyState(Icons.Default.NotificationsNone, copyFor(language, "You're all caught up"), copyFor(language, "New Univance updates will appear here."), foreground)
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(notices) { notice ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(cardColor).clickable {
                        if (!notice.read) {
                            FirebaseFirestore.getInstance().collection("notifications").document(notice.id).update("read", true)
                            val index = notices.indexOf(notice)
                            if (index >= 0) notices[index] = notice.copy(read = true)
                        }
                    }.padding(15.dp), verticalAlignment = Alignment.Top) {
                        Icon(if (notice.read) Icons.Default.NotificationsNone else Icons.Default.NotificationsActive, null, tint = if (notice.read) muted else cyan)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(notice.title, color = foreground, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(4.dp))
                            Text(notice.body, color = muted, fontSize = 12.sp, lineHeight = 18.sp)
                        }
                        if (!notice.read) Box(Modifier.size(7.dp).clip(CircleShape).background(cyan))
                    }
                }
            }
        }
    }
}

private data class ActivityEntry(val id: String, val kind: String, val reference: String, val summary: String, val status: String)

@Composable
private fun HistoryScreen(
    modifier: Modifier, language: String, user: FirebaseUser?, onGoogleSignIn: () -> Unit,
    foreground: Color, cardColor: Color, onOpenSupport: (String) -> Unit
) {
    val entries = remember { mutableStateListOf<ActivityEntry>() }
    var loading by remember { mutableStateOf(false) }
    LaunchedEffect(user?.uid) {
        entries.clear()
        if (user != null) {
            loading = true
            val db = FirebaseFirestore.getInstance()
            var completed = 0
            fun finish() { completed++; if (completed == 3) loading = false }
            db.collection("tickets").whereEqualTo("ownerUid", user.uid)
                .orderBy("createdAt", com.google.firebase.firestore.Query.Direction.DESCENDING).limit(30).get()
                .addOnSuccessListener { result ->
                    result.documents.forEach { d ->
                        entries.add(ActivityEntry(d.id, "Travel request", d.getString("reference") ?: d.id.take(8), (d.getString("departureCity") ?: "") + " → " + (d.getString("destinationCity") ?: ""), d.getString("status") ?: "submitted"))
                    }
                    finish()
                }.addOnFailureListener { finish() }
            db.collection("activityParticipations").whereEqualTo("ownerUid", user.uid)
                .orderBy("joinedAt", com.google.firebase.firestore.Query.Direction.DESCENDING).limit(30).get()
                .addOnSuccessListener { result ->
                    result.documents.forEach { d ->
                        entries.add(ActivityEntry(d.id, "Daily activity", d.getString("activityId") ?: d.id.take(8), "Participation", d.getString("status") ?: "joined"))
                    }
                    finish()
                }.addOnFailureListener { finish() }
            db.collection("supportTickets").whereEqualTo("ownerUid", user.uid)
                .orderBy("updatedAt", com.google.firebase.firestore.Query.Direction.DESCENDING).limit(30).get()
                .addOnSuccessListener { result ->
                    result.documents.forEach { d ->
                        entries.add(ActivityEntry(d.id, "Support request", d.getString("reference") ?: d.id.take(8), d.getString("subject") ?: "Support", d.getString("status") ?: "open"))
                    }
                    finish()
                }.addOnFailureListener { finish() }
        }
    }
    Column(modifier.fillMaxSize().padding(22.dp)) {
        Text(copyFor(language, "Your activity"), color = foreground, fontSize = 25.sp, fontWeight = FontWeight.Bold)
        Text(copyFor(language, "Travel requests and support history"), color = muted, fontSize = 12.sp)
        Spacer(Modifier.height(16.dp))
        when {
            user == null -> {
                Text(copyFor(language, "Sign in to view your request history."), color = muted)
                Button(onClick = onGoogleSignIn, modifier = Modifier.fillMaxWidth()) { Text(copyFor(language, "Continue with Google")) }
            }
            loading -> CircularProgressIndicator(color = cyan)
            entries.isEmpty() -> EmptyState(Icons.Default.Inbox, copyFor(language, "No activity yet"), copyFor(language, "Your travel requests and support tickets will appear here."), foreground)
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(entries) { item ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(cardColor).clickable(enabled = item.kind == "Support request") { onOpenSupport(item.id) }.padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (item.kind == "Travel request") Icons.Default.ConfirmationNumber else Icons.Default.SupportAgent, null, tint = cyan)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(copyFor(language, item.kind) + " · " + item.reference, color = foreground, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text(item.summary, color = muted, fontSize = 11.sp)
                        }
                        Text(copyFor(language, item.status.replace("_", " ")), color = cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

private data class PublishedItem(val id: String, val title: String, val description: String, val imageUrl: String, val destinationUrl: String, val price: String = "", val currency: String = "", val availability: String = "", val startsAt: String = "", val endsAt: String = "")
private fun PublishedItem.isCurrentlyAvailable(): Boolean {
    val now = System.currentTimeMillis()
    val start = startsAt.takeIf { it.isNotBlank() }?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() } ?: Long.MIN_VALUE
    val end = endsAt.takeIf { it.isNotBlank() }?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() } ?: Long.MAX_VALUE
    return now >= start && now <= end
}

private data class UpdateInfo(val versionName: String, val message: String, val updateUrl: String, val forceUpdate: Boolean)

@Composable
private fun SupportThreadScreen(
    modifier: Modifier, language: String, ticketId: String, user: FirebaseUser?, foreground: Color,
    cardColor: Color, back: () -> Unit
) {
    val messages = remember { mutableStateListOf<UserNotice>() }
    var subject by remember { mutableStateOf("Support conversation") }
    var status by remember { mutableStateOf("open") }
    var reply by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    val context = LocalContext.current
    DisposableEffect(ticketId, user?.uid) {
        if (user != null && ticketId.isNotBlank()) {
            loading = true
            val db = FirebaseFirestore.getInstance()
            val ticketListener = db.collection("supportTickets").document(ticketId).addSnapshotListener { ticket, _ ->
                if (ticket != null && ticket.exists()) {
                    subject = ticket.getString("subject") ?: subject
                    status = ticket.getString("status") ?: status
                }
            }
            val messagesListener = db.collection("supportTickets").document(ticketId).collection("messages")
                .orderBy("createdAt", com.google.firebase.firestore.Query.Direction.ASCENDING)
                .addSnapshotListener { result, error ->
                    if (error == null && result != null) {
                        messages.clear()
                        result.documents.forEach { d ->
                            val attachments = (d.get("attachments") as? List<*>)?.mapNotNull { item ->
                                (item as? Map<*, *>)?.get("storagePath") as? String
                            } ?: emptyList()
                            messages.add(UserNotice(d.id, d.getString("senderUid") ?: "", d.getString("body") ?: "", false, attachments))
                        }
                    }
                    loading = false
                }
            onDispose { ticketListener.remove(); messagesListener.remove() }
        } else {
            onDispose { }
        }
    }
    Column(modifier.fillMaxSize().padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back) { Icon(Icons.Default.ArrowBack, null, tint = foreground) }
            Column(Modifier.weight(1f)) {
                Text(subject, color = foreground, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text(copyFor(language, "Status") + ": " + copyFor(language, status.replace("_", " ")), color = muted, fontSize = 11.sp)
            }
        }
        when {
            user == null -> Text(copyFor(language, "Sign in to view this support conversation."), color = muted)
            loading -> CircularProgressIndicator(color = cyan)
            else -> LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                items(messages) { message ->
                    val mine = message.title == user.uid
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(if (mine) Color(0xFF203A52) else cardColor).padding(13.dp)) {
                        Text(copyFor(language, if (mine) "You" else "Univance Support"), color = if (mine) cyan else foreground, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        Spacer(Modifier.height(4.dp))
                        Text(message.body, color = foreground, fontSize = 13.sp, lineHeight = 19.sp)
                        message.attachmentPaths.forEachIndexed { index, path ->
                            TextButton(onClick = {
                                FirebaseStorage.getInstance().reference.child(path).downloadUrl
                                    .addOnSuccessListener { uri -> context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                                    .addOnFailureListener { error -> Toast.makeText(context, error.localizedMessage ?: "Attachment unavailable", Toast.LENGTH_LONG).show() }
                            }) { Text(copyFor(language, "Open attachment") + " ${index + 1}") }
                        }
                    }
                }
            }
        }
        if (user != null && status != "closed") {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicTextField(reply, { reply = it }, Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(cardColor).padding(14.dp), textStyle = androidx.compose.ui.text.TextStyle(color = foreground, fontSize = 13.sp), decorationBox = { inner -> if (reply.isEmpty()) Text(copyFor(language, "Write a reply…"), color = muted); inner() })
                Spacer(Modifier.width(8.dp))
                IconButton(enabled = reply.isNotBlank() && !sending, onClick = {
                    sending = true
                    FirebaseFunctions.getInstance().getHttpsCallable("replyToSupportTicket").call(mapOf("ticketId" to ticketId, "body" to reply))
                        .addOnSuccessListener { reply = ""; sending = false }
                        .addOnFailureListener { error -> sending = false; Toast.makeText(context, error.localizedMessage ?: "Could not send reply", Toast.LENGTH_LONG).show() }
                }) { Icon(Icons.Default.Send, contentDescription = copyFor(language, "Send"), tint = cyan) }
            }
        } else if (user != null) {
            Text(copyFor(language, "This support request is closed."), color = muted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun BrandDetailsScreen(modifier: Modifier, brandId: String, language: String, foreground: Color, cardColor: Color, back: () -> Unit) {
    var brandName by remember { mutableStateOf("Brand") }
    val products = remember { mutableStateListOf<PublishedItem>() }
    var loading by remember { mutableStateOf(false) }
    val context = LocalContext.current
    LaunchedEffect(brandId) {
        if (FirebaseApp.getApps(context).isNotEmpty()) {
            loading = true
            val db = FirebaseFirestore.getInstance()
            db.collection("brands").document(brandId).get().addOnSuccessListener { brand ->
                val resolvedBrandName = brand.getString("title") ?: "Brand"
                brandName = resolvedBrandName
                db.collection("catalog").whereEqualTo("brand", resolvedBrandName).whereEqualTo("status", "published").limit(50).get()
                    .addOnSuccessListener { result ->
                        products.clear()
                        result.documents.forEach { d -> products.add(PublishedItem(d.id, d.getString("title") ?: "Product", d.getString("description") ?: "", d.getString("imageUrl") ?: "", d.getString("destinationUrl") ?: "", d.get("price")?.toString() ?: "", d.getString("currency") ?: "", d.getString("availability") ?: "", d.getString("startsAt") ?: "", d.getString("endsAt") ?: "")) }
                        loading = false
                    }.addOnFailureListener { loading = false }
            }.addOnFailureListener { loading = false }
        }
    }
    Column(modifier.fillMaxSize().padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back) { Icon(Icons.Default.ArrowBack, null, tint = foreground) }
            Text(brandName, color = foreground, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        Text(copyFor(language, "Officially configured brand catalogue"), color = muted, fontSize = 11.sp)
        Spacer(Modifier.height(14.dp))
        when {
            loading -> CircularProgressIndicator(color = cyan)
            products.isEmpty() -> Text(copyFor(language, "No published catalogue items for this brand yet."), color = muted, fontSize = 13.sp)
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(products) { item ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(cardColor).padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (item.imageUrl.startsWith("https://")) AsyncImage(model = item.imageUrl, contentDescription = item.title, modifier = Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
                        else Icon(Icons.Default.Inventory2, null, tint = cyan, modifier = Modifier.size(54.dp))
                        Spacer(Modifier.width(12.dp))
                        Column { Text(item.title, color = foreground, fontWeight = FontWeight.Bold); Text(item.description, color = muted, fontSize = 11.sp); if (item.price.isNotBlank()) Text(item.price + " " + item.currency, color = cyan, fontWeight = FontWeight.Bold, fontSize = 12.sp); if (item.availability.isNotBlank()) Text(item.availability, color = muted, fontSize = 10.sp) }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyState(icon: ImageVector, title: String, subtitle: String, foreground: Color) {
    val transition = rememberInfiniteTransition(label = "empty-state")
    val alpha by transition.animateFloat(0.55f, 1f, infiniteRepeatable(tween(1600), RepeatMode.Reverse), label = "empty-pulse")
    Column(Modifier.fillMaxWidth().padding(vertical = 26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(76.dp).clip(CircleShape).background(Color(0xFF203A52).copy(alpha = alpha)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = title, tint = cyan.copy(alpha = alpha), modifier = Modifier.size(34.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text(title, color = foreground, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        Spacer(Modifier.height(5.dp))
        Text(subtitle, color = muted, fontSize = 12.sp, lineHeight = 18.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}
