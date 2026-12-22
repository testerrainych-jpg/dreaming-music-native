package com.dreaming.music

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

// ============ sheet akun: ganti password & sambung cloud ============

private val ERR = Color(0xFFD64545)

fun changePasswordSheet() {
    Ov.show {
        var old by remember { mutableStateOf("") }
        var nw by remember { mutableStateOf("") }
        var cf by remember { mutableStateOf("") }
        var err by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        val f = Flow()
        SheetTitle("Ganti password", f.m(0f, 10f))
        Field(old, { old = it; err = "" }, f.m(0f, 10f), placeholder = "Password lama", password = true)
        Field(nw, { nw = it; err = "" }, f.m(0f, 10f), placeholder = "Password baru (min. 6 karakter)", password = true)
        Field(cf, { cf = it; err = "" }, f.m(0f, 6f), placeholder = "Ulangi password baru", password = true)
        T(err, 14f, color = ERR, modifier = Modifier.padding(top = 8.dp), lh = 19f)
        SheetRow(f.m(6f, 0f)) {
            Btn("Batal", ghost = true, k = BtnK.Sheet) { Ov.close() }
            Btn(if (busy) "Menyimpan\u2026" else "Simpan", k = BtnK.Sheet) {
                if (!busy) {
                    busy = true
                    AppScope.launch {
                        val e = Acct.changePassword(old, nw, cf)
                        busy = false
                        if (e == null) { Ov.close(); Ov.toast("Password diganti \u2713") } else err = e
                    }
                }
            }
        }
    }
}

fun connectCloudSheet() {
    Ov.show {
        var pw by remember { mutableStateOf("") }
        var err by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        val f = Flow()
        SheetTitle("Sambungkan ke cloud", f.m(0f, 8f))
        T("Masukkan passwordmu agar streak dan rekap Kenang-kenangan tersimpan di cloud, dan bisa dibuka di HP lain.", 15f, alpha = .8f, lh = 21f, modifier = f.m(0f, 12f))
        Field(pw, { pw = it; err = "" }, f.m(0f, 6f), placeholder = "Password", password = true)
        T(err, 14f, color = ERR, modifier = Modifier.padding(top = 8.dp), lh = 19f)
        SheetRow(f.m(6f, 0f)) {
            Btn("Batal", ghost = true, k = BtnK.Sheet) { Ov.close() }
            Btn(if (busy) "Menyambungkan\u2026" else "Sambungkan", k = BtnK.Sheet) {
                if (!busy) {
                    busy = true
                    AppScope.launch {
                        val e = Acct.connect(pw)
                        busy = false
                        if (e == null) { Ov.close(); Ov.toast("Tersambung ke cloud \u2713") } else err = e
                    }
                }
            }
        }
    }
}
