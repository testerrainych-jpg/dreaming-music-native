package com.dreaming.music

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

fun doLogin(u0: String, p: String, c: String, reg: Boolean): String? {
    val u = u0.trim().lowercase()
    val us = Dm.users()
    if (u.length < 3) return "Username minimal 3 karakter"
    if (p.length < 4) return "Password minimal 4 karakter"
    if (reg) {
        if (us.has(u)) return "Username sudah dipakai"
        if (p != c) return "Konfirmasi password tidak sama"
        us.put(u, Dm.hash(p))
        Dm.putStr("users", us.toString())
    } else {
        if (!us.has(u)) return "Akun tidak ditemukan, silakan daftar"
        if (us.optString(u) != Dm.hash(p)) return "Password salah"
    }
    Dm.setSession(u)
    onSessionStart()
    Dm.page = "home"
    Ov.toast("Selamat datang, $u ♡")
    return null
}

@Composable
fun LoginScreen() {
    val pal = LocalPal.current
    var reg by remember { mutableStateOf(false) }
    var u by remember { mutableStateOf("") }
    var p by remember { mutableStateOf("") }
    var c by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }
    Box(
        Modifier.fillMaxSize().background(pal.bg).plainClick { }.padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier
                .widthIn(max = 380.dp)
                .fillMaxWidth()
                .pop(0, Unit, 700, CssEase)
                .softShadow(30.dp, pal.shadowStrong, 40.dp, 14.dp)
                .clip(RoundedCornerShape(30.dp))
                .background(pal.wh)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 30.dp)
        ) {
            T("Welcome!", 28f, color = pal.p, weight = 700, align = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            T("masuk untuk melihat profilmu", 14f, alpha = .7f, align = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 18.dp))
            Row(
                Modifier.fillMaxWidth().padding(bottom = 16.dp).clip(RoundedCornerShape(20.dp)).background(pal.ch).padding(4.dp)
            ) {
                for ((i, lab) in listOf("Masuk", "Daftar").withIndex()) {
                    val on = (i == 1) == reg
                    Box(
                        Modifier.weight(1f).height(38.dp)
                            .tap { reg = i == 1; err = "" }
                            .then(if (on) Modifier.softShadow(16.dp, Color(0x11000000), 8.dp, 2.dp) else Modifier)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (on) pal.wh else Color.Transparent),
                        contentAlignment = Alignment.Center
                    ) { T(lab, 14f, color = pal.pd) }
                }
            }
            Field(u, { u = it }, placeholder = "Username", h = 48f, fs = 16f, rd = 16f, padX = 16f,
                keyboard = KeyboardOptions(keyboardType = KeyboardType.Text))
            Spacer(Modifier.height(14.dp))
            Field(p, { p = it }, placeholder = "Password", h = 48f, fs = 16f, rd = 16f, padX = 16f, password = !show)
            Spacer(Modifier.height(14.dp))
            if (reg) {
                Field(c, { c = it }, placeholder = "Ulangi password", h = 48f, fs = 16f, rd = 16f, padX = 16f, password = !show)
                Spacer(Modifier.height(14.dp))
            }
            Row(
                Modifier.plainClick { show = !show }.padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(16.dp).clip(RoundedCornerShape(3.dp))
                        .background(if (show) pal.p else Color.Transparent)
                        .border(BorderStroke(1.5.dp, if (show) pal.p else pal.tx.copy(alpha = .6f)), RoundedCornerShape(3.dp)),
                    contentAlignment = Alignment.Center
                ) { if (show) Ic("check", 12f, Color.White) }
                T("tampilkan password", 13f)
            }
            T(err, 13f, color = Color(0xFFDD3333), modifier = Modifier.padding(vertical = 2.dp).heightIn18())
            Box(Modifier.padding(top = 6.dp)) {
                Btn(if (reg) "Daftar" else "Masuk", k = BtnK.Login, modifier = Modifier.fillMaxWidth()) {
                    val r = doLogin(u, p, c, reg)
                    if (r != null) err = r else { err = ""; p = ""; c = "" }
                }
            }
        }
    }
}

private fun Modifier.heightIn18(): Modifier = this.then(Modifier.height(18.dp))
