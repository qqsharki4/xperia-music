package icu.xperia.music.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import icu.xperia.music.tg.Accounts
import icu.xperia.music.tg.human
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LoginScreen(state: TdApi.AuthorizationState) {
    val td = LocalTd.current
    val accounts by Accounts.list.collectAsState()
    val account = accounts.find { it.id == td.accountId } ?: return
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var editKeys by remember { mutableStateOf(false) }
    var proxies by remember { mutableStateOf(false) }
    val paramsError by td.paramsError.collectAsState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(state) { error = null; busy = false }

    if (proxies) return ProxyScreen { proxies = false }

    fun run(function: TdApi.Function<TdApi.Ok>) {
        error = null
        busy = true
        scope.launch {
            try { td.send(function) } catch (e: Exception) { error = e.human() } finally { busy = false }
        }
    }

    Column(
        Modifier.fillMaxSize().systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(112.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(MaterialTheme.colorScheme.primary), Alignment.Center) {
            Icon(Icons.Rounded.MusicNote, null, Modifier.size(56.dp), MaterialTheme.colorScheme.onPrimary)
        }
        Text("Xperia Music", style = MaterialTheme.typography.displaySmall)
        val needKeys = editKeys || (state is TdApi.AuthorizationStateWaitTdlibParameters && (!account.hasApi || paramsError != null))
        when {
            needKeys -> ApiKeys(paramsError) { id, hash -> editKeys = false; td.setApi(id, hash) }
            state is TdApi.AuthorizationStateWaitTdlibParameters -> CircularProgressIndicator()
            state is TdApi.AuthorizationStateWaitPhoneNumber -> {
                Field("Номер телефона", "С кодом страны, например +7…", KeyboardType.Phone, busy) {
                    run(TdApi.SetAuthenticationPhoneNumber(it, null))
                }
                OutlinedButton({ run(TdApi.RequestQrCodeAuthentication(longArrayOf())) }, enabled = !busy) { Text("Войти по QR-коду") }
                TextButton({ editKeys = true }) { Text("Изменить api_id и api_hash") }
            }
            state is TdApi.AuthorizationStateWaitCode -> {
                val where = when (state.codeInfo.type) {
                    is TdApi.AuthenticationCodeTypeTelegramMessage -> "Код пришёл в приложение Telegram"
                    is TdApi.AuthenticationCodeTypeSms -> "Код пришёл в SMS"
                    is TdApi.AuthenticationCodeTypeFragment -> "Код пришёл на fragment.com"
                    else -> "Код отправлен на ${state.codeInfo.phoneNumber}"
                }
                Field("Код", where, KeyboardType.Number, busy) { run(TdApi.CheckAuthenticationCode(it)) }
                if (state.codeInfo.nextType != null) TextButton({ run(TdApi.ResendAuthenticationCode(TdApi.ResendCodeReasonUserRequest())) }) {
                    Text("Отправить код другим способом")
                }
                Restart()
            }
            state is TdApi.AuthorizationStateWaitPassword -> {
                val hint = if (state.passwordHint.isNullOrEmpty()) "Облачный пароль Telegram" else "Подсказка: ${state.passwordHint}"
                Field("Пароль", hint, KeyboardType.Password, busy) { run(TdApi.CheckAuthenticationPassword(it)) }
                Restart()
            }
            state is TdApi.AuthorizationStateWaitOtherDeviceConfirmation -> {
                Qr(state.link)
                Text(
                    "Открой Telegram на другом устройстве: Настройки → Устройства → Подключить устройство",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Restart()
            }
            state is TdApi.AuthorizationStateWaitEmailAddress -> {
                Field("Почта", "Telegram просит привязать почту для входа", KeyboardType.Email, busy) {
                    run(TdApi.SetAuthenticationEmailAddress(it))
                }
                Restart()
            }
            state is TdApi.AuthorizationStateWaitEmailCode -> {
                Field("Код из письма", state.codeInfo?.emailAddressPattern.orEmpty(), KeyboardType.Text, busy) {
                    run(TdApi.CheckAuthenticationEmailCode(TdApi.EmailAddressAuthenticationCode(it)))
                }
                Restart()
            }
            state is TdApi.AuthorizationStateWaitRegistration -> {
                Text("На этом номере нет аккаунта. Создай его в обычном Telegram и вернись сюда.")
                Restart()
            }
            else -> {
                Text("Telegram просит шаг, который здесь не поддержан. Попробуй войти по QR-коду.")
                Restart()
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (state !is TdApi.AuthorizationStateWaitTdlibParameters) {
            ConnectionLine()
            TextButton({ proxies = true }) { Text("Прокси этого аккаунта") }
        }
        // Второй и следующие аккаунты можно не добавлять и вернуться
        accounts.firstOrNull { it.id != account.id && it.name.isNotEmpty() }?.let { other ->
            TextButton({ Accounts.switchTo(other.id); td.remove() }) { Text("Не добавлять, вернуться в «${other.name}»") }
        }
    }
}

@Composable
private fun Restart() {
    val td = LocalTd.current
    TextButton({ td.post(TdApi.LogOut()) }) { Text("Начать заново") }
}

@Composable
fun ConnectionLine(modifier: Modifier = Modifier) {
    val c by LocalTd.current.connection.collectAsState()
    val text = when (c) {
        is TdApi.ConnectionStateWaitingForNetwork -> "Нет сети"
        is TdApi.ConnectionStateConnectingToProxy -> "Подключаюсь к прокси…"
        is TdApi.ConnectionStateConnecting -> "Подключаюсь к Telegram…"
        is TdApi.ConnectionStateUpdating -> "Обновляю…"
        else -> return
    }
    Text(text, modifier, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun ApiKeys(error: String?, onSave: (Int, String) -> Unit) {
    val context = LocalContext.current
    val current = LocalTd.current.accountId
    val accounts by Accounts.list.collectAsState()
    val own = accounts.find { it.id == current }
    var id by remember { mutableStateOf(own?.apiId?.takeIf { it > 0 }?.toString().orEmpty()) }
    var hash by remember { mutableStateOf(own?.apiHash.orEmpty()) }
    val okId = id.trim().toIntOrNull()?.takeIf { it > 1 }
    val okHash = hash.trim().lowercase().takeIf { it.matches(Regex("[0-9a-f]{32}")) }
    Text(
        "Нужны ключи Telegram API, у каждого аккаунта они могут быть свои. Получить их можно бесплатно на my.telegram.org: API development tools → создать приложение. " +
            "Хранятся только на этом телефоне.",
        style = MaterialTheme.typography.bodyMedium,
    )
    OutlinedTextField(id, { id = it }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), label = { Text("api_id") }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
    OutlinedTextField(hash, { hash = it }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), label = { Text("api_hash") }, singleLine = true,
        supportingText = { Text("32 символа: цифры и буквы a–f") })
    accounts.filter { it.id != current && it.hasApi }.distinctBy { it.apiId }.forEach { other ->
        AssistChip({ id = other.apiId.toString(); hash = other.apiHash }, { Text("Взять как у «${other.label}»") })
    }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    Button({ onSave(okId!!, okHash!!) }, Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled = okId != null && okHash != null) { Text("Продолжить") }
    TextButton({ context.openLink("https://my.telegram.org/apps") }) { Text("Получить ключи") }
}

@Composable
private fun Field(label: String, hint: String, type: KeyboardType, busy: Boolean, onSubmit: (String) -> Unit) {
    var value by remember(label) { mutableStateOf("") }
    OutlinedTextField(
        value, { value = it }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), label = { Text(label) }, supportingText = { Text(hint) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = type),
        visualTransformation = if (type == KeyboardType.Password) PasswordVisualTransformation() else VisualTransformation.None,
    )
    Button(
        { onSubmit(if (type == KeyboardType.Password) value else value.trim()) },
        Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled = value.isNotBlank() && !busy,
    ) { Text(if (busy) "Подожди…" else "Дальше") }
}

@Composable
private fun Qr(link: String) {
    val image = remember(link) {
        val m = QRCodeWriter().encode(link, BarcodeFormat.QR_CODE, 0, 0)
        val pixels = IntArray(m.width * m.height) { if (m[it % m.width, it / m.width]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
        android.graphics.Bitmap.createBitmap(pixels, m.width, m.height, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
    }
    Image(image, "QR-код для входа", Modifier.size(240.dp).background(Color.White), filterQuality = FilterQuality.None)
}
