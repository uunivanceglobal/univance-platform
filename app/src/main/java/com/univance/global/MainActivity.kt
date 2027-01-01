package com.univance.global

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); setContent { UnivanceApp() } }
}

private data class Feature(val title: String, val subtitle: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val locked: Boolean = false)
@Composable private fun UnivanceApp() {
    var page by remember { mutableStateOf("Home") }
    var language by remember { mutableStateOf("English") }
    val features = listOf(
        Feature("Live Streaming","Cricket, shows & live events",Icons.Default.PlayCircle),
        Feature("Book Your Tickets","Pakistan intercity travel",Icons.Default.ConfirmationNumber,true),
        Feature("Discover & Earn","Explore global opportunities",Icons.Default.Explore,true),
        Feature("Promotions","Curated announcements",Icons.Default.LocalOffer),
        Feature("Daily Activities","Your activity center",Icons.Default.TaskAlt),
        Feature("Marketplace","Explore global brands",Icons.Default.Storefront),
        Feature("Help & Support","We're here to help",Icons.Default.SupportAgent),
        Feature("Notifications","Your latest updates",Icons.Default.Notifications)
    )
    MaterialTheme(colorScheme = darkColorScheme(primary=Color(0xFF7C9BFF), background=Color(0xFF090F20), surface=Color(0xFF151F35))) {
        Scaffold(containerColor=Color(0xFF090F20), bottomBar={
            NavigationBar(containerColor=Color(0xFF111A2D)) {
                listOf("Home","Search","History","Profile").forEach { item ->
                    NavigationBarItem(selected=page==item,onClick={page=item},icon={Icon(when(item){"Search"->Icons.Default.Search;"History"->Icons.Default.History;"Profile"->Icons.Default.Person;else->Icons.Default.Home},null)},label={Text(item)})
                }
            }
        }) { pad ->
            Column(Modifier.fillMaxSize().padding(pad).padding(horizontal=20.dp)) {
                Spacer(Modifier.height(18.dp))
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text("UNIVANCE",color=Color.White,fontSize=23.sp,fontWeight=FontWeight.Black,letterSpacing=2.sp); Text("YOUR WORLD. CONNECTED.",color=Color(0xFF9AAAC8),fontSize=10.sp,letterSpacing=1.5.sp) }
                    IconButton(onClick={page="Notifications"}) { Icon(Icons.Default.Notifications,null,tint=Color.White) }
                }
                Spacer(Modifier.height(22.dp))
                if(page=="Home") {
                    Box(Modifier.fillMaxWidth().height(164.dp).background(Brush.linearGradient(listOf(Color(0xFF304C9A),Color(0xFF6C3FA2))),RoundedCornerShape(24.dp)).padding(20.dp)) {
                        Column(Modifier.align(Alignment.CenterStart)) { Text("A world of possibilities",color=Color.White,fontSize=22.sp,fontWeight=FontWeight.Bold); Spacer(Modifier.height(8.dp)); Text("Discover services, experiences and opportunities.",color=Color(0xFFE0E6FF),fontSize=13.sp) }
                    }
                    Spacer(Modifier.height(16.dp))
                    Card(colors=CardDefaults.cardColors(containerColor=Color(0xFF182943)),shape=RoundedCornerShape(14.dp)) { Text("  Welcome to Univance  •  Your global platform",Modifier.padding(14.dp),color=Color(0xFFDDE6FF),fontSize=12.sp) }
                    Spacer(Modifier.height(20.dp))
                    Text("Explore Univance",color=Color.White,fontSize=19.sp,fontWeight=FontWeight.Bold)
                    Spacer(Modifier.height(12.dp))
                    LazyVerticalGrid(columns=GridCells.Fixed(2),horizontalArrangement=Arrangement.spacedBy(12.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                        items(features) { f -> Card(Modifier.fillMaxWidth().height(132.dp).clickable { page=f.title },shape=RoundedCornerShape(18.dp),colors=CardDefaults.cardColors(containerColor=Color(0xFF151F35))) {
                            Column(Modifier.padding(15.dp),verticalArrangement=Arrangement.SpaceBetween) { Icon(f.icon,null,tint=Color(0xFF91AAFF),modifier=Modifier.size(28.dp)); Column { Text(f.title,color=Color.White,fontWeight=FontWeight.SemiBold,fontSize=14.sp); Text(if(f.locked)"Upgrade required" else f.subtitle,color=Color(0xFF9AAAC8),fontSize=10.sp,maxLines=1) } }
                        } }
                    }
                } else if(page=="Profile") {
                    Text("Your account",color=Color.White,fontSize=24.sp,fontWeight=FontWeight.Bold)
                    Spacer(Modifier.height(20.dp)); Text("Language",color=Color.White)
                    listOf("English","اردو","中文","हिन्दी").forEach { lang -> Row(Modifier.fillMaxWidth().clickable{language=lang}.padding(vertical=12.dp),verticalAlignment=Alignment.CenterVertically){Text(lang, modifier=Modifier.weight(1f), color=Color.White); if(language==lang) Icon(Icons.Default.Check,null,tint=Color(0xFF91AAFF))} }
                    Spacer(Modifier.height(20.dp)); Button(onClick={page="Upgrade Your Account"}){Text("Upgrade Your Account")}
                } else {
                    Text(page,color=Color.White,fontSize=24.sp,fontWeight=FontWeight.Bold)
                    Spacer(Modifier.height(14.dp))
                    Text(when(page){"Live Streaming"->"No authorized live content is available yet. Check back soon.";"Book Your Tickets"->"Ticket requests will be available to upgraded accounts. No advance payment is collected through Univance.";"Discover & Earn"->"Global discovery experiences are coming soon. Rewards are not enabled.";"Upgrade Your Account"->"Soon you'll be able to upgrade your account and unlock additional Univance services.";"Marketplace"->"Global brand experiences are coming soon.";"Promotions"->"No promotions are active yet.";"Daily Activities"->"Your Task Center is coming soon.";"Search"->"Search configured Univance content as it becomes available.";"History"->"Your requests, support tickets and notifications will appear here.";"Notifications"->"You're all caught up.";"Help & Support"->"Support requests will be available soon.";else->"Coming soon."},color=Color(0xFFB7C4DE),fontSize=15.sp)
                    Spacer(Modifier.height(20.dp)); OutlinedButton(onClick={page="Home"}){Text("Back to Home")}
                }
            }
        }
    }
}
