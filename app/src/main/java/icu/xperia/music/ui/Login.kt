package icu.xperia.music.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PersonOff
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QuestionMark
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import icu.xperia.music.Demo
import icu.xperia.music.tg.Accounts
import icu.xperia.music.tg.human
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi

private enum class Stage { KEYS, WAIT, PHONE, CODE, PASSWORD, QR, EMAIL, EMAIL_CODE, NOBODY, UNKNOWN }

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
        if (busy) return
        error = null
        busy = true
        scope.launch {
            try { td.send(function) } catch (e: Exception) { error = e.human() } finally { busy = false }
        }
    }

    val stage = when {
        editKeys || (state is TdApi.AuthorizationStateWaitTdlibParameters && (!account.hasApi || paramsError != null)) -> Stage.KEYS
        state is TdApi.AuthorizationStateWaitTdlibParameters -> Stage.WAIT
        state is TdApi.AuthorizationStateWaitPhoneNumber -> Stage.PHONE
        state is TdApi.AuthorizationStateWaitCode -> Stage.CODE
        state is TdApi.AuthorizationStateWaitPassword -> Stage.PASSWORD
        state is TdApi.AuthorizationStateWaitOtherDeviceConfirmation -> Stage.QR
        state is TdApi.AuthorizationStateWaitEmailAddress -> Stage.EMAIL
        state is TdApi.AuthorizationStateWaitEmailCode -> Stage.EMAIL_CODE
        state is TdApi.AuthorizationStateWaitRegistration -> Stage.NOBODY
        else -> Stage.UNKNOWN
    }
    // С первого шага назад идти некуда, кроме другого аккаунта
    val other = accounts.firstOrNull { it.id != account.id && it.name.isNotEmpty() }
    val back: (() -> Unit)? = when {
        editKeys -> { -> editKeys = false }
        stage != Stage.KEYS && stage != Stage.PHONE && stage != Stage.WAIT -> { -> td.post(TdApi.LogOut()) }
        other != null -> { -> Accounts.switchTo(other.id); td.remove() }
        else -> null
    }

    Box(Modifier.fillMaxSize()) {
        Backdrop()
        Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                if (back != null) Round(Icons.AutoMirrored.Rounded.ArrowBack, if (stage == Stage.PHONE || stage == Stage.KEYS) "Назад" else "Начать заново", false, back)
                if (back != null && other != null && !editKeys && (stage == Stage.PHONE || stage == Stage.KEYS))
                    Text("Вернуться в «${other.name}»", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            AnimatedContent(stage to state, contentKey = { it.first }, transitionSpec = {
                val d = if (targetState.first.ordinal >= initialState.first.ordinal) 1 else -1
                (fadeIn(tween(260, 80)) + slideInHorizontally(spring(0.85f, 380f)) { it / 5 * d }) togetherWith (fadeOut(tween(120)) + slideOutHorizontally(spring(1f, 380f)) { -it / 5 * d })
            }, label = "stage") { (step, now) ->
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    when (step) {
                        Stage.KEYS -> {
                            Hero(step, "Ключи Telegram", "С ними прога ходит в Telegram от твоего имени. Хранятся только на этом телефоне")
                            ApiKeys(paramsError) { id, hash -> editKeys = false; td.setApi(id, hash) }
                        }
                        Stage.WAIT -> Hero(step, "Xperia Music", "Подключаюсь…")
                        Stage.PHONE -> {
                            Hero(step, "Xperia Music", "Твоя музыка из Telegram. Войди в свой аккаунт")
                            Single("Номер телефона", "С кодом страны, например +7…", KeyboardType.Phone, "Дальше", busy, error) { run(TdApi.SetAuthenticationPhoneNumber(it, null)) }
                            Spacer(Modifier.height(20.dp))
                            GroupRow(0, 3, "Войти по QR-коду", "Если Telegram открыт на другом устройстве", leading = { Badge(Icons.Rounded.QrCode2) }, onClick = { run(TdApi.RequestQrCodeAuthentication(longArrayOf())) })
                            GroupRow(1, 3, "Прокси этого аккаунта", "Если Telegram не подключается", leading = { Badge(Icons.Rounded.VpnKey) }, onClick = { proxies = true })
                            GroupRow(2, 3, "Ключи Telegram", "api_id ${account.apiId}", leading = { Badge(Icons.Rounded.Key) }, onClick = { editKeys = true })
                        }
                        Stage.CODE -> (now as? TdApi.AuthorizationStateWaitCode)?.let { s ->
                            val length = when (val t = s.codeInfo.type) {
                                is TdApi.AuthenticationCodeTypeTelegramMessage -> t.length
                                is TdApi.AuthenticationCodeTypeSms -> t.length
                                is TdApi.AuthenticationCodeTypeCall -> t.length
                                is TdApi.AuthenticationCodeTypeFragment -> t.length
                                is TdApi.AuthenticationCodeTypeMissedCall -> t.length
                                else -> 0
                            }
                            Hero(step, "Введи код", when (val t = s.codeInfo.type) {
                                is TdApi.AuthenticationCodeTypeTelegramMessage -> "Он пришёл сообщением в Telegram на другом устройстве"
                                is TdApi.AuthenticationCodeTypeSms -> "Он пришёл в SMS на ${s.codeInfo.phoneNumber.phone()}"
                                is TdApi.AuthenticationCodeTypeCall -> "Его продиктуют по телефону ${s.codeInfo.phoneNumber.phone()}"
                                is TdApi.AuthenticationCodeTypeMissedCall -> "Тебе позвонят с номера ${t.phoneNumberPrefix}… Код это его последние цифры"
                                is TdApi.AuthenticationCodeTypeFragment -> "Он пришёл на fragment.com"
                                else -> "Он отправлен на ${s.codeInfo.phoneNumber.phone()}"
                            })
                            if (length in 3..8) CodeField(length, busy, error) { run(TdApi.CheckAuthenticationCode(it)) }
                            else Single("Код", "", KeyboardType.Text, "Дальше", busy, error) { run(TdApi.CheckAuthenticationCode(it)) }
                            if (s.codeInfo.nextType != null) Resend(s.codeInfo) { run(TdApi.ResendAuthenticationCode(TdApi.ResendCodeReasonUserRequest())) }
                        }
                        Stage.PASSWORD -> (now as? TdApi.AuthorizationStateWaitPassword)?.let { s ->
                            Hero(step, "Облачный пароль", "Его ты сам задал в настройках Telegram")
                            Single("Пароль", if (s.passwordHint.isNullOrEmpty()) "" else "Подсказка: ${s.passwordHint}", KeyboardType.Password, "Войти", busy, error) { run(TdApi.CheckAuthenticationPassword(it)) }
                        }
                        Stage.QR -> (now as? TdApi.AuthorizationStateWaitOtherDeviceConfirmation)?.let { s ->
                            Text("Вход по QR-коду", Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center)
                            Spacer(Modifier.height(24.dp))
                            Qr(s.link)
                            Spacer(Modifier.height(20.dp))
                            Column(Modifier.widthIn(max = 480.dp)) {
                                Step("1", "Открой Telegram на другом устройстве")
                                Step("2", "Настройки → Устройства → Подключить устройство")
                                Step("3", "Наведи камеру на этот код")
                            }
                            Problem(error)
                        }
                        Stage.EMAIL -> {
                            Hero(step, "Почта", "Telegram просит привязать её для входа")
                            Single("Почта", "", KeyboardType.Email, "Дальше", busy, error) { run(TdApi.SetAuthenticationEmailAddress(it)) }
                        }
                        Stage.EMAIL_CODE -> {
                            val info = (now as? TdApi.AuthorizationStateWaitEmailCode)?.codeInfo
                            Hero(step, "Код из письма", "Он отправлен на ${info?.emailAddressPattern.orEmpty()}")
                            fun check(code: String) = run(TdApi.CheckAuthenticationEmailCode(TdApi.EmailAddressAuthenticationCode(code)))
                            if ((info?.length ?: 0) in 3..8) CodeField(info!!.length, busy, error, ::check) else Single("Код", "", KeyboardType.Text, "Дальше", busy, error, ::check)
                        }
                        Stage.NOBODY -> Hero(step, "Аккаунта нет", "На этом номере нет Telegram. Создай аккаунт в обычном приложении и вернись сюда")
                        Stage.UNKNOWN -> Hero(step, "Не получилось", "Telegram просит шаг, которого здесь нет. Вернись назад и попробуй войти по QR-коду")
                    }
                }
            }
            if (state !is TdApi.AuthorizationStateWaitTdlibParameters) ConnectionLine(Modifier.padding(top = 20.dp))
        }
    }
}

private fun String.phone() = if (startsWith("+")) this else "+$this"

/** Две большие фигуры за содержимым, медленно вращаются. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Backdrop() {
    val c = MaterialTheme.colorScheme
    val turn = rememberInfiniteTransition(label = "backdrop").animateFloat(0f, 360f, infiniteRepeatable(tween(90_000, easing = LinearEasing), RepeatMode.Restart), label = "turn")
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.align(Alignment.TopEnd).offset(130.dp, (-110).dp).size(340.dp).graphicsLayer { rotationZ = turn.value }.clip(MaterialShapes.Cookie12Sided.toShape()).background(c.primaryContainer.copy(alpha = 0.55f)))
        Box(Modifier.align(Alignment.BottomStart).offset((-150).dp, 120.dp).size(320.dp).graphicsLayer { rotationZ = -turn.value }.clip(MaterialShapes.Clover4Leaf.toShape()).background(c.tertiaryContainer.copy(alpha = 0.45f)))
    }
}

/** Значок шага на вращающейся фигуре, заголовок и пояснение. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Hero(stage: Stage, title: String, text: String) {
    val c = MaterialTheme.colorScheme
    val (icon: ImageVector, shape: Shape) = when (stage) {
        Stage.KEYS -> Icons.Rounded.Key to MaterialShapes.Clover4Leaf.toShape()
        Stage.WAIT, Stage.PHONE -> Icons.Rounded.MusicNote to MaterialShapes.Cookie9Sided.toShape()
        Stage.CODE -> Icons.Rounded.Sms to MaterialShapes.Cookie6Sided.toShape()
        Stage.PASSWORD -> Icons.Rounded.Lock to MaterialShapes.Cookie12Sided.toShape()
        Stage.EMAIL, Stage.EMAIL_CODE -> Icons.Rounded.AlternateEmail to MaterialShapes.Flower.toShape()
        Stage.NOBODY -> Icons.Rounded.PersonOff to MaterialShapes.Sunny.toShape()
        else -> Icons.Rounded.QuestionMark to MaterialShapes.Sunny.toShape()
    }
    val turn = rememberInfiniteTransition(label = "hero").animateFloat(0f, 360f, infiniteRepeatable(tween(24_000, easing = LinearEasing), RepeatMode.Restart), label = "turn")
    val grow = remember { Animatable(0.6f) }
    LaunchedEffect(Unit) { grow.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow)) }
    Box(Modifier.padding(top = 8.dp).size(136.dp).graphicsLayer { scaleX = grow.value; scaleY = grow.value }, Alignment.Center) {
        Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = turn.value }.clip(shape).background(c.primary))
        if (stage == Stage.WAIT) LoadingIndicator(Modifier.size(72.dp), color = c.onPrimary) else Icon(icon, null, Modifier.size(60.dp), c.onPrimary)
    }
    Text(title, Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp), style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center)
    Text(text, Modifier.padding(start = 32.dp, end = 32.dp, top = 8.dp, bottom = 24.dp).widthIn(max = 420.dp), style = MaterialTheme.typography.bodyLarge, color = c.onSurfaceVariant, textAlign = TextAlign.Center)
}

/** Поле без рамки, залитое цветом. Общее для входа и прокси. */
@Composable
internal fun Input(
    value: String, label: String, modifier: Modifier = Modifier, hint: String = "", type: KeyboardType = KeyboardType.Text, wrong: Boolean = false,
    single: Boolean = true, onDone: (() -> Unit)? = null, onChange: (String) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    var open by remember { mutableStateOf(false) }
    val secret = type == KeyboardType.Password
    TextField(
        value, onChange, modifier.fillMaxWidth().padding(horizontal = 16.dp), shape = RoundedCornerShape(26.dp), label = { Text(label) }, singleLine = single, isError = wrong,
        supportingText = if (hint.isEmpty()) null else { { Text(hint) } },
        trailingIcon = if (!secret) null else { { IconButton({ open = !open }) { Icon(if (open) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, if (open) "Скрыть" else "Показать") } } },
        visualTransformation = if (secret && !open) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = type, imeAction = if (onDone != null) ImeAction.Done else ImeAction.Default),
        keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
        colors = TextFieldDefaults.colors(
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, disabledIndicatorColor = Color.Transparent, errorIndicatorColor = Color.Transparent,
            focusedContainerColor = c.surfaceContainerHighest, unfocusedContainerColor = c.surfaceContainerHigh, errorContainerColor = c.errorContainer,
        ),
    )
}

/** Главная кнопка шага. Пока Telegram думает, на ней крутится фигура. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun BigButton(text: String, enabled: Boolean, busy: Boolean = false, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val on = enabled && !busy
    Box(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth().graphicsLayer { alpha = if (on || busy) 1f else 0.4f }.bouncy(RoundedCornerShape(26.dp), enabled = on, onClick = onClick)
            .background(c.primary).heightIn(min = 64.dp), Alignment.Center,
    ) {
        if (busy) LoadingIndicator(Modifier.size(44.dp), color = c.onPrimary) else Text(text, color = c.onPrimary, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun Problem(text: String?) {
    val c = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth().animateContentSize()) {
        if (text != null) Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.errorContainer).padding(16.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Icon(Icons.Rounded.Error, null, tint = c.onErrorContainer)
            Text(text, color = c.onErrorContainer, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Шаг с одним полем. */
@Composable
private fun Single(label: String, hint: String, type: KeyboardType, action: String, busy: Boolean, error: String?, onSubmit: (String) -> Unit) {
    var value by remember { mutableStateOf("") }
    val submit = { if (value.isNotBlank() && !busy) onSubmit(if (type == KeyboardType.Password) value else value.trim()) }
    Input(value, label, hint = hint, type = type, wrong = error != null, onDone = submit) { value = it }
    Problem(error)
    Spacer(Modifier.height(12.dp))
    BigButton(action, value.isNotBlank(), busy, submit)
}

/** Код по клеточкам. Последняя цифра сразу отправляет его, а неверный код встряхивает поле и стирается. */
@Composable
private fun CodeField(length: Int, busy: Boolean, error: String?, onSubmit: (String) -> Unit) {
    val c = MaterialTheme.colorScheme
    var value by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val shake = remember { Animatable(0f) }
    LaunchedEffect(Unit) { if (!Demo.on) { delay(350); runCatching { focus.requestFocus() } } }
    LaunchedEffect(error) {
        if (error == null) return@LaunchedEffect
        value = ""
        for (x in listOf(14f, -12f, 9f, -6f, 0f)) shake.animateTo(x, tween(55))
    }
    BasicTextField(
        value, { new ->
            val digits = new.filter { it.isDigit() }.take(length)
            if (digits != value && !busy) { value = digits; if (digits.length == length) onSubmit(digits) }
        },
        Modifier.focusRequester(focus).graphicsLayer { translationX = shake.value * density },
        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        decorationBox = { _ ->
            Row(Modifier.padding(horizontal = 16.dp).widthIn(max = 420.dp).fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                repeat(length) { i ->
                    val now = i == value.length && !busy
                    Box(
                        Modifier.weight(1f).height(68.dp).clip(RoundedCornerShape(if (i < value.length) 26.dp else 18.dp))
                            .background(if (error != null && value.isEmpty()) c.errorContainer else if (i < value.length) c.primaryContainer else c.surfaceContainerHigh)
                            .then(if (now) Modifier.border(2.dp, c.primary, RoundedCornerShape(18.dp)) else Modifier), Alignment.Center,
                    ) {
                        AnimatedContent(value.getOrNull(i), transitionSpec = { (scaleIn(spring(0.55f, 600f), 0.3f) + fadeIn()) togetherWith (scaleOut() + fadeOut()) }, label = "digit") { d ->
                            Text(d?.toString().orEmpty(), style = MaterialTheme.typography.headlineMedium, color = c.onPrimaryContainer)
                        }
                    }
                }
            }
        },
    )
    Problem(error)
    if (busy) Text("Проверяю…", Modifier.padding(top = 14.dp), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
}

/** Другой способ получить код. Telegram разрешает его не сразу. */
@Composable
private fun Resend(info: TdApi.AuthenticationCodeInfo, onClick: () -> Unit) {
    var left by remember(info) { mutableIntStateOf(info.timeout) }
    LaunchedEffect(info) { while (left > 0) { delay(1000); left-- } }
    val how = when (info.nextType) {
        is TdApi.AuthenticationCodeTypeSms -> "Прислать код в SMS"
        is TdApi.AuthenticationCodeTypeCall, is TdApi.AuthenticationCodeTypeMissedCall, is TdApi.AuthenticationCodeTypeFlashCall -> "Получить код звонком"
        else -> "Отправить код другим способом"
    }
    Spacer(Modifier.height(24.dp))
    GroupRow(0, 1, how, if (left > 0) "Можно через ${left / 60}:${(left % 60).toString().padStart(2, '0')}" else "Если код так и не пришёл", leading = { Badge(Icons.Rounded.Refresh) },
        onClick = { if (left <= 0) onClick() })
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
    val ready = okId != null && okHash != null
    val save = { if (okId != null && okHash != null) onSave(okId, okHash) }
    Input(id, "api_id", type = KeyboardType.Number) { id = it }
    Spacer(Modifier.height(8.dp))
    Input(hash, "api_hash", hint = "32 символа: цифры и буквы a–f", onDone = save) { hash = it }
    Problem(error)
    Spacer(Modifier.height(12.dp))
    BigButton("Продолжить", ready, onClick = save)
    Spacer(Modifier.height(20.dp))
    val others = accounts.filter { it.id != current && it.hasApi }.distinctBy { it.apiId }
    others.forEachIndexed { i, other ->
        GroupRow(i, others.size + 1, "Взять как у «${other.label}»", "api_id ${other.apiId}", leading = { Badge(Icons.Rounded.Key) }, onClick = { id = other.apiId.toString(); hash = other.apiHash })
    }
    GroupRow(others.size, others.size + 1, "Получить ключи", "Бесплатно на my.telegram.org: API development tools → создать приложение",
        leading = { Badge(Icons.AutoMirrored.Rounded.OpenInNew) }, onClick = { context.openLink("https://my.telegram.org/apps") })
}

/** Цифра в кружке. */
@Composable
internal fun Bubble(text: String) {
    val c = MaterialTheme.colorScheme
    Box(Modifier.size(32.dp).clip(CircleShape).background(c.primaryContainer), Alignment.Center) { Text(text, color = c.onPrimaryContainer, style = MaterialTheme.typography.titleSmall) }
}

@Composable
private fun Qr(link: String) {
    val image = remember(link) {
        val m = QRCodeWriter().encode(link, BarcodeFormat.QR_CODE, 0, 0)
        val pixels = IntArray(m.width * m.height) { if (m[it % m.width, it / m.width]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
        android.graphics.Bitmap.createBitmap(pixels, m.width, m.height, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
    }
    Box(Modifier.clip(RoundedCornerShape(36.dp)).background(Color.White).padding(14.dp)) {
        Image(image, "QR-код для входа", Modifier.size(252.dp), filterQuality = FilterQuality.None)
    }
}
