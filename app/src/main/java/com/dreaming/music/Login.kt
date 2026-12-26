package com.dreaming.music

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Logo "G" Google (empat warna). */
@Composable
fun GoogleG(sz: Float) {
    Canvas(Modifier.size(sz.dp)) {
        val w = size.width
        val sw = w * .20f
        val r = (w - sw) / 2f
        val tl = Offset(sw / 2f, sw / 2f)
        val sq = Size(w - sw, w - sw)
        fun arc(c: Color, st: Float, sp: Float) = drawArc(c, st, sp, false, tl, sq, style = Stroke(sw, cap = StrokeCap.Butt))
        arc(Color(0xFFEA4335), 215f, 105f)
        arc(Color(0xFFFBBC05), 140f, 76f)
        arc(Color(0xFF34A853), 45f, 96f)
        arc(Color(0xFF4285F4), -2f, 48f)
        // palang biru
        drawRect(Color(0xFF4285F4), Offset(w / 2f, w / 2f - sw / 2f), Size(r + sw / 2f, sw))
    }
}

@Composable
fun GoogleBtn(label: String, busy: Boolean, onClick: () -> Unit) {
    val pal = LocalPal.current
    Row(
        Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(24.dp)).background(Color.White)
            .border(1.dp, Color(0xFFDADCE0), RoundedCornerShape(24.dp)).tap(enabled = !busy, scale = .98f, onClick = onClick),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
    ) {
        GoogleG(20f)
        Spacer(Modifier.size(10.dp))
        T(label, 15f, color = Color(0xFF3C4043), weight = 600, softWrap = false)
    }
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
    var busy by remember { mutableStateOf(false) }
    Box(
        Modifier.fillMaxSize().background(pal.bg).drawBehind {
            if (Dm.glass) {
                val h = pal.h
                glowBlob(.12f, .06f, .62f, .36f, hsl(h, 88f, 64f, .30f), .72f)
                glowBlob(.96f, .38f, .58f, .34f, hsl(h + 38f, 82f, 62f, .22f), .74f)
                glowBlob(.24f, .96f, .70f, .40f, hsl(h - 32f, 82f, 60f, .20f), .76f)
            }
        }.plainClick { }.padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier
                .widthIn(max = 380.dp)
                .fillMaxWidth()
                .pop(0, Unit, 700, CssEase)
                .panel(30f, pal.wh, shadow = pal.shadowStrong, shBlur = 40f, shDy = 14f, clip = true)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 30.dp)
        ) {
            T("Welcome!", 28f, color = pal.p, weight = 700, align = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            T("masuk untuk melihat profilmu", 14f, alpha = .7f, align = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 18.dp))
            Segmented(listOf("Masuk", "Daftar"), if (reg) 1 else 0, { if (!busy) { reg = it == 1; err = "" } })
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
                Modifier.plainClick { show = !show },
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ChromeCheck(show, 13f)
                T("tampilkan password", 13f)
            }
            T(err, 13f, color = Color(0xFFDD3333), modifier = Modifier.padding(vertical = 2.dp).heightIn18())
            Box(Modifier.padding(top = 6.dp)) {
                Btn(if (busy) "Memproses…" else if (reg) "Daftar" else "Masuk", k = BtnK.Login, modifier = Modifier.fillMaxWidth()) {
                    if (busy) return@Btn
                    busy = true; err = ""
                    AppScope.launch {
                        val r = try { if (reg) Acct.register(u, p, c) else Acct.login(u, p) } catch (e: Throwable) { "Terjadi kesalahan, coba lagi" }
                        busy = false
                        if (r != null) err = r else { err = ""; p = ""; c = "" }
                    }
                }
            }
            if (reg) T("Password minimal 6 karakter. Username: huruf kecil, angka, titik, garis bawah atau strip.", 11.5f, alpha = .6f, modifier = Modifier.padding(top = 8.dp))
            // ---- atau dengan Google ----
            Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f).height(1.dp).background(pal.pd.copy(alpha = .25f)))
                T("atau", 12.5f, alpha = .6f)
                Box(Modifier.weight(1f).height(1.dp).background(pal.pd.copy(alpha = .25f)))
            }
            GoogleBtn("Lanjutkan dengan Google", busy) {
                if (busy) return@GoogleBtn
                val a = Dm.act
                if (!Cloud.enabled || !Cloud.googleReady || a == null) { err = "Login Google belum diaktifkan di versi ini."; return@GoogleBtn }
                busy = true; err = ""
                AppScope.launch {
                    val r = try { Acct.google(a) } catch (e: Throwable) { "Login Google gagal, coba lagi" }
                    busy = false
                    if (r != null) err = r
                }
            }
            if (Cloud.enabled) T("Progres dengarmu (streak, jam, lagu favorit) tersimpan di cloud dan ikut ke HP mana pun kamu masuk.", 11.5f, alpha = .6f, modifier = Modifier.padding(top = 12.dp), align = TextAlign.Center)
        }
    }
}

private fun Modifier.heightIn18(): Modifier = this.then(Modifier.heightIn(min = 18.dp))
