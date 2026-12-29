package icu.xperia.music.ui

import android.content.Context
import android.telephony.TelephonyManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PersonOff
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QuestionMark
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import icu.xperia.music.Demo
import icu.xperia.music.data.Country
import icu.xperia.music.data.Phones
import icu.xperia.music.tg.Accounts
import icu.xperia.music.tg.human
import java.text.Collator
import java.util.Locale
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi

private enum class Stage { KEYS, WAIT, PHONE, CODE, PASSWORD, QR, EMAIL, EMAIL_CODE, NOBODY, UNKNOWN }

/** Вход в аккаунт. Крупный заголовок, карточки как в настройках, одна широкая кнопка и цифры на своей клавиатуре. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LoginScreen(state: TdApi.AuthorizationState) {
    val td = LocalTd.current
    val accounts by Accounts.list.collectAsState()
    val account = accounts.find { it.id == td.accountId } ?: return
    val context = LocalContext.current
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var editKeys by remember { mutableStateOf(false) }
    var changePhone by remember(state) { mutableStateOf(false) }
    var over by remember { mutableStateOf("") } // экран поверх: proxy или country
    val phone = remember { PhoneInput(context) }
    val paramsError by td.paramsError.collectAsState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(state) { error = null; busy = false }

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
        state is TdApi.AuthorizationStateWaitPhoneNumber || changePhone -> Stage.PHONE
        state is TdApi.AuthorizationStateWaitCode -> Stage.CODE
        state is TdApi.AuthorizationStateWaitPassword -> Stage.PASSWORD
        state is TdApi.AuthorizationStateWaitOtherDeviceConfirmation -> Stage.QR
        state is TdApi.AuthorizationStateWaitEmailAddress -> Stage.EMAIL
        state is TdApi.AuthorizationStateWaitEmailCode -> Stage.EMAIL_CODE
        state is TdApi.AuthorizationStateWaitRegistration -> Stage.NOBODY
        else -> Stage.UNKNOWN
    }
    val other = remember(accounts) { Accounts.returnFrom(account.id) }
    val back: (() -> Unit)? = when {
        editKeys -> { -> editKeys = false }
        // Номер можно ввести заново, не начиная вход сначала
        stage in setOf(Stage.CODE, Stage.PASSWORD, Stage.EMAIL, Stage.EMAIL_CODE, Stage.NOBODY) -> { -> error = null; changePhone = true }
        stage == Stage.QR || stage == Stage.UNKNOWN -> { -> td.post(TdApi.LogOut()) }
        other != null -> { -> Accounts.backToSettings = true; Accounts.switchTo(other.id); td.remove() }
        else -> null
    }
    val gesture = rememberBack(back != null && over.isEmpty()) { back?.invoke() }

    val routes = remember { mutableStateListOf<Route>() }
    CompositionLocalProvider(LocalRoutes provides routes) { Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().under { routes.firstOrNull() }.background(MaterialTheme.colorScheme.background).follow(gesture).systemBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                if (back != null) Round(Icons.AutoMirrored.Rounded.ArrowBack, "Назад", false, back)
                if (state !is TdApi.AuthorizationStateWaitTdlibParameters) ConnectionLine()
            }
            AnimatedContent(stage to state, Modifier.weight(1f), contentKey = { it.first }, transitionSpec = {
                val d = if (targetState.first.ordinal >= initialState.first.ordinal) 1 else -1
                (fadeIn(tween(220, 60)) + slideInHorizontally(spring(1f, 420f)) { it / 3 * d }) togetherWith (fadeOut(tween(120)) + slideOutHorizontally(spring(1f, 420f)) { -it / 3 * d })
            }, label = "stage") { (step, now) ->
                when (step) {
                    Stage.KEYS -> ApiKeys(paramsError) { id, hash -> editKeys = false; td.setApi(id, hash) }
                    Stage.WAIT -> Box(Modifier.fillMaxSize(), Alignment.Center) { LoadingIndicator(Modifier.size(72.dp)) }
                    Stage.PHONE -> PhonePage(phone, busy, error, { over = "country" }, { run(TdApi.RequestQrCodeAuthentication(longArrayOf())) }, { over = "proxy" }, { editKeys = true }) { run(TdApi.SetAuthenticationPhoneNumber(it, null)) }
                    Stage.CODE -> (now as? TdApi.AuthorizationStateWaitCode)?.codeInfo?.let { info ->
                        val number = phone.pretty(info.phoneNumber)
                        val (length, text) = when (val t = info.type) {
                            is TdApi.AuthenticationCodeTypeTelegramMessage -> t.length to "Код пришёл сообщением в Telegram на другом твоём устройстве"
                            is TdApi.AuthenticationCodeTypeSms -> t.length to "Код пришёл в SMS на номер $number"
                            is TdApi.AuthenticationCodeTypeCall -> t.length to "Код продиктуют по телефону $number"
                            is TdApi.AuthenticationCodeTypeMissedCall -> t.length to "Тебе позвонят с номера ${t.phoneNumberPrefix}… Код это его последние цифры"
                            is TdApi.AuthenticationCodeTypeFragment -> t.length to "Код пришёл на fragment.com"
                            else -> 0 to "Код отправлен на $number"
                        }
                        val inApp = info.type is TdApi.AuthenticationCodeTypeTelegramMessage
                        val resend: (@Composable () -> Unit)? = if (info.nextType == null) null else { -> Resend(info) { run(TdApi.ResendAuthenticationCode(TdApi.ResendCodeReasonUserRequest())) } }
                        CodePage(if (inApp) Icons.Rounded.Devices else Icons.Rounded.Sms, if (inApp) "Проверь Telegram" else "Введи код", text, length, busy, error, resend) { run(TdApi.CheckAuthenticationCode(it)) }
                    }
                    Stage.PASSWORD -> (now as? TdApi.AuthorizationStateWaitPassword)?.let { s ->
                        FieldPage(Icons.Rounded.Lock, "Облачный пароль", "У аккаунта включена двухэтапная проверка. Введи пароль, который задал в Telegram", "Пароль",
                            if (s.passwordHint.isNullOrEmpty()) "" else "Подсказка: ${s.passwordHint}", KeyboardType.Password, busy, error) { run(TdApi.CheckAuthenticationPassword(it)) }
                    }
                    Stage.QR -> (now as? TdApi.AuthorizationStateWaitOtherDeviceConfirmation)?.let { s ->
                        Page("Войти по номеру телефона", quiet = true, onNext = { td.post(TdApi.LogOut()) }) {
                            Words("Вход по QR-коду", "")
                            Box(Modifier.fillMaxWidth().padding(vertical = 20.dp), Alignment.Center) { Qr(s.link) }
                            Step("1", "Открой Telegram на другом устройстве")
                            Step("2", "Настройки → Устройства → Подключить устройство")
                            Step("3", "Наведи камеру на этот код")
                            Wrong(error)
                            Row(Modifier.padding(start = 16.dp, top = 12.dp)) { Chip(Icons.Rounded.Shield, "Прокси") { over = "proxy" } }
                        }
                    }
                    Stage.EMAIL -> FieldPage(Icons.Rounded.AlternateEmail, "Добавь почту", "Telegram просит привязать её для входа", "Почта", "", KeyboardType.Email, busy, error) { run(TdApi.SetAuthenticationEmailAddress(it)) }
                    Stage.EMAIL_CODE -> {
                        val info = (now as? TdApi.AuthorizationStateWaitEmailCode)?.codeInfo
                        CodePage(Icons.Rounded.AlternateEmail, "Проверь почту", "Код отправлен на ${info?.emailAddressPattern.orEmpty()}", info?.length ?: 0, busy, error, null) {
                            run(TdApi.CheckAuthenticationEmailCode(TdApi.EmailAddressAuthenticationCode(it)))
                        }
                    }
                    Stage.NOBODY -> Page { Sign(Icons.Rounded.PersonOff); Words("Аккаунта нет", "На этом номере нет Telegram. Создай аккаунт в обычном приложении и вернись сюда") }
                    Stage.UNKNOWN -> Page { Sign(Icons.Rounded.QuestionMark); Words("Не получилось", "Telegram просит шаг, которого здесь нет. Вернись назад и попробуй войти по QR-коду") }
                }
            }
        }
        if (over.isNotEmpty()) Layer(onClosed = { over = "" }) { close ->
            if (over == "proxy") ProxyScreen(close) else CountryScreen(phone, close)
        }
    } }
}

/** Шаг входа: содержимое сверху, под ним широкая кнопка и, если нужны цифры, клавиатура. */
@Composable
private fun Page(
    next: String? = null, busy: Boolean = false, quiet: Boolean = false, onNext: () -> Unit = {},
    keypad: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 12.dp), content = content)
        if (next != null) Box(Modifier.padding(bottom = 12.dp)) {
            if (quiet) Tile(Icons.Rounded.Phone, next, Modifier.fillMaxWidth().padding(horizontal = 16.dp), onClick = onNext) else BigButton(next, true, busy, onNext)
        }
        keypad?.invoke()
    }
}

/** Крупный значок шага на медленно вращающейся фигуре. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Sign(icon: ImageVector) {
    val c = MaterialTheme.colorScheme
    val grow = remember { Animatable(0.5f) }
    LaunchedEffect(Unit) { grow.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow)) }
    val turn = rememberInfiniteTransition(label = "sign").animateFloat(0f, 360f, infiniteRepeatable(tween(24_000, easing = LinearEasing)), label = "turn")
    Box(Modifier.padding(start = 20.dp, top = 8.dp, bottom = 20.dp).graphicsLayer { scaleX = grow.value; scaleY = grow.value }.size(96.dp), Alignment.Center) {
        Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = turn.value }.clip(MaterialShapes.Cookie9Sided.toShape()).background(c.primary))
        Icon(icon, null, Modifier.size(44.dp), c.onPrimary)
    }
}

@Composable
private fun Words(title: String, text: String) {
    Text(title, Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.displaySmall)
    if (text.isNotEmpty()) Text(text, Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Wrong(text: String?) {
    Box(Modifier.fillMaxWidth().animateContentSize()) {
        if (text != null) Text(text, Modifier.padding(horizontal = 20.dp, vertical = 10.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
    }
}

/** Залитое поле с подписью внутри. Активное обводится. */
@Composable
private fun Frame(label: String, focused: Boolean, wrong: Boolean, modifier: Modifier = Modifier, shape: Shape = card(26), content: @Composable RowScope.() -> Unit) {
    val c = MaterialTheme.colorScheme
    val line by animateColorAsState(if (wrong) c.error else if (focused) c.primary else c.primary.copy(alpha = 0f), label = "frame")
    Column(modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(shape).background(c.surfaceContainerHigh).border(2.dp, line, shape).padding(horizontal = 20.dp, vertical = 12.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = if (wrong) c.error else if (focused) c.primary else c.onSurfaceVariant)
        Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically, content = content)
    }
}

/** Небольшая кнопка с иконкой: другие способы войти и настройки связи. */
@Composable
private fun Chip(icon: ImageVector, text: String, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(Modifier.bouncy(CircleShape, onClick = onClick).background(c.secondaryContainer).height(44.dp).padding(start = 14.dp, end = 18.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(20.dp), c.onSecondaryContainer)
        Text(text, color = c.onSecondaryContainer, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
    }
}

/** Встряхивает содержимое при каждой ошибке. */
@Composable
private fun rememberShake(vararg on: Any?): Animatable<Float, *> {
    val shake = remember { Animatable(0f) }
    LaunchedEffect(*on) { if (on.any { it != null && it != 0 }) for (x in listOf(14f, -12f, 9f, -6f, 0f)) shake.animateTo(x, tween(55)) }
    return shake
}

private fun Modifier.shaken(by: Animatable<Float, *>) = graphicsLayer { translationX = by.value * density }

/** Номер, который набирают: живёт, пока открыт вход, поэтому при возврате с кода не стирается. */
private class PhoneInput(context: Context) {
    val phones = Phones(context.assets.open("countries.txt").bufferedReader().readText())
    var code by mutableStateOf(TextFieldValue())
    var number by mutableStateOf(TextFieldValue())
    var country by mutableStateOf<Country?>(null)
    var toNumber by mutableIntStateOf(0) // растёт, когда курсору пора к номеру

    init {
        val phone = context.getSystemService(TelephonyManager::class.java)
        val iso = listOf(phone?.simCountryIso, phone?.networkCountryIso, Locale.getDefault().country).firstOrNull { !it.isNullOrEmpty() }.orEmpty()
        phones.byIso(iso)?.let(::choose)
    }

    fun choose(c: Country) { country = c; code = end(c.code); toNumber++ }

    fun typeCode(value: TextFieldValue) {
        val digits = value.text.filter { it.isDigit() }
        val same = phones.byCode(digits)
        when {
            digits == code.text -> code = value.copy(text = digits)
            same != null -> { country = same; code = end(digits); if (!phones.longer(digits)) toNumber++ }
            digits.isEmpty() || phones.longer(digits) -> { country = null; code = end(digits) }
            else -> whole(digits)
        }
    }

    fun typeNumber(value: TextFieldValue) {
        val digits = value.text.filter { it.isDigit() }.take(18)
        when {
            '+' in value.text -> whole(digits)
            // Вставили номер вида 8 916 …
            digits.length == 11 && number.text.length < 10 && code.text == "7" && digits[0] in "78" -> number = end(digits.drop(1))
            digits == value.text -> number = value
            else -> number = end(digits)
        }
    }

    /** Номер целиком, с кодом страны. */
    private fun whole(digits: String) {
        val (c, rest) = phones.split(digits) ?: run { code = end(digits.take(3)); country = null; return }
        country = c; code = end(c.code); number = end(rest); toNumber++
    }

    private fun end(text: String) = TextFieldValue(text, TextRange(text.length))

    fun pretty(full: String): String {
        val digits = full.filter { it.isDigit() }
        val (c, rest) = phones.split(digits) ?: return "+$digits"
        return "+${c.code} ${Phones.format(rest, c.mask)}"
    }
}

@Composable
private fun PhonePage(phone: PhoneInput, busy: Boolean, error: String?, onCountry: () -> Unit, onQr: () -> Unit, onProxy: () -> Unit, onKeys: () -> Unit, onSubmit: (String) -> Unit) {
    val c = MaterialTheme.colorScheme
    val codeFocus = remember { FocusRequester() }
    val numberFocus = remember { FocusRequester() }
    var onCode by remember { mutableStateOf(false) }
    var onNumber by remember { mutableStateOf(false) }
    var missing by remember { mutableIntStateOf(0) }
    LaunchedEffect(phone.toNumber) { runCatching { (if (phone.code.text.isEmpty()) codeFocus else numberFocus).requestFocus() } }
    val shake = rememberShake(error, missing)
    val full = "+${phone.code.text} ${Phones.format(phone.number.text, phone.country?.mask.orEmpty())}"
    val submit: () -> Unit = { if (phone.code.text.isEmpty() || phone.number.text.length < 4) { missing++ } else onSubmit("+" + phone.code.text + phone.number.text) }
    Page("Дальше", busy, onNext = submit, keypad = {
        Keypad({ d -> if (onCode) phone.typeCode(phone.code.plus(d)) else phone.typeNumber(phone.number.plus(d)) }) { all ->
            if (onCode) phone.typeCode(phone.code.minus(all))
            else if (phone.number.text.isEmpty()) { runCatching { codeFocus.requestFocus() }; phone.typeCode(phone.code.minus(all)) }
            else phone.typeNumber(phone.number.minus(all))
        }
    }) {
        Words("Вход в Telegram", "Введи номер аккаунта, в котором лежит музыка")
        Spacer(Modifier.height(20.dp))
        val now = phone.country
        GroupRow(0, 2, now?.name ?: if (phone.code.text.isEmpty()) "Выбери страну" else "Такого кода нет", "Страна", onClick = onCountry,
            leading = { Box(Modifier.size(44.dp).clip(CircleShape).background(c.secondaryContainer), Alignment.Center) { Text(now?.flag ?: "?", style = MaterialTheme.typography.titleLarge, color = c.onSecondaryContainer) } },
            trailing = { Icon(Icons.Rounded.ChevronRight, "Выбрать страну", Modifier.padding(end = 12.dp), c.onSurfaceVariant) })
        Spacer(Modifier.height(3.dp))
        val round = rounded(26)
        Frame("Номер телефона", onCode || onNumber, error != null, Modifier.shaken(shake), RoundedCornerShape(minOf(round, 6.dp), minOf(round, 6.dp), round, round)) {
            val style = MaterialTheme.typography.headlineSmall.copy(color = c.onSurface)
            NoKeyboard {
                Text("+", style = style)
                BasicTextField(phone.code, phone::typeCode, Modifier.width(IntrinsicSize.Min).defaultMinSize(minWidth = 16.dp).focusRequester(codeFocus).onFocusChanged { onCode = it.isFocused }.semantics { contentDescription = "Код страны" },
                    singleLine = true, textStyle = style, cursorBrush = SolidColor(c.primary))
                Spacer(Modifier.width(10.dp))
                val mask = now?.mask.orEmpty()
                BasicTextField(phone.number, phone::typeNumber, Modifier.weight(1f).focusRequester(numberFocus).onFocusChanged { onNumber = it.isFocused }.semantics { contentDescription = "Номер $full" },
                    singleLine = true, textStyle = style, cursorBrush = SolidColor(c.primary), visualTransformation = remember(mask, c) { PhoneLook(mask, c.onSurfaceVariant.copy(alpha = 0.4f)) },
                    keyboardActions = KeyboardActions(onDone = { submit() }))
            }
        }
        Wrong(error)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 12.dp), Arrangement.spacedBy(8.dp)) {
            Chip(Icons.Rounded.QrCode2, "QR-код") { if (!busy) onQr() }
            Chip(Icons.Rounded.Shield, "Прокси", onProxy)
            Chip(Icons.Rounded.Key, "Ключи", onKeys)
        }
    }
}

private fun TextFieldValue.plus(d: Char) = TextFieldValue(text.replaceRange(selection.min, selection.max, d.toString()), TextRange(selection.min + 1))
private fun TextFieldValue.minus(all: Boolean) = when {
    all -> TextFieldValue()
    !selection.collapsed -> TextFieldValue(text.removeRange(selection.min, selection.max), TextRange(selection.min))
    selection.start == 0 -> this
    else -> TextFieldValue(text.removeRange(selection.start - 1, selection.start), TextRange(selection.start - 1))
}

/** Расставляет пробелы и показывает нулями, сколько цифр осталось. В самом поле остаются только цифры. */
private class PhoneLook(private val mask: String, private val hint: Color) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val typed = Phones.format(text.text, mask)
        val shown = buildAnnotatedString { append(typed); withStyle(SpanStyle(hint)) { append(Phones.rest(text.length, mask).replace('#', '0')) } }
        val ends = typed.indices.filter { typed[it].isDigit() }.map { it + 1 }
        return TransformedText(shown, object : OffsetMapping {
            override fun originalToTransformed(offset: Int) = if (offset <= 0) 0 else ends.getOrElse(offset - 1) { typed.length }
            override fun transformedToOriginal(offset: Int) = ends.count { it <= offset }
        })
    }
}

/** Поле остаётся настоящим (курсор, вставка), но системная клавиатура к нему не открывается. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun NoKeyboard(content: @Composable () -> Unit) = CompositionLocalProvider(LocalSoftwareKeyboardController provides null) {
    InterceptPlatformTextInput({ _, _ -> awaitCancellation() }) { content() }
}

/** Клавиатура с цифрами, как на экране набора номера. onDelete(true): стереть всё. */
@Composable
private fun Keypad(onDigit: (Char) -> Unit, onDelete: (Boolean) -> Unit) {
    val c = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val shape = CircleShape
    fun tick() = haptic.performHapticFeedback(HapticFeedbackType.KeyboardTap)
    @Composable
    fun RowScope.Digit(d: Char) = Box(Modifier.weight(1f).bouncy(shape) { tick(); onDigit(d) }.background(c.surfaceContainer).height(52.dp), Alignment.Center) {
        Text(d.toString(), style = MaterialTheme.typography.headlineSmall, color = c.onSurface)
    }
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp), Arrangement.spacedBy(6.dp)) {
        for (row in 0..2) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) { for (i in row * 3..row * 3 + 2) Digit('1' + i) }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
            Spacer(Modifier.weight(1f))
            Digit('0')
            Box(Modifier.weight(1f).bouncy(shape, { tick(); onDelete(true) }) { tick(); onDelete(false) }.height(52.dp), Alignment.Center) { Icon(Icons.AutoMirrored.Rounded.Backspace, "Стереть", tint = c.onSurface) }
        }
    }
}

/** Код по клеточкам. Последняя цифра сразу отправляет его, а неверный код встряхивает поле и стирается. */
@Composable
private fun CodePage(icon: ImageVector, title: String, text: String, length: Int, busy: Boolean, error: String?, resend: (@Composable () -> Unit)?, onSubmit: (String) -> Unit) {
    if (length !in 3..8) return FieldPage(icon, title, text, "Код", "", KeyboardType.Text, busy, error, onSubmit)
    val c = MaterialTheme.colorScheme
    var value by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val shake = rememberShake(error)
    fun type(new: String) {
        val digits = new.filter { it.isDigit() }.take(length)
        if (digits != value && !busy) { value = digits; if (digits.length == length) onSubmit(digits) }
    }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    LaunchedEffect(error) { if (error != null) value = "" }
    Page(keypad = { Keypad({ type(value + it) }) { all -> type(if (all) "" else value.dropLast(1)) } }) {
        Sign(icon)
        Words(title, text)
        Spacer(Modifier.height(28.dp))
        NoKeyboard {
            BasicTextField(value, ::type, Modifier.focusRequester(focus).shaken(shake), singleLine = true, decorationBox = { _ ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), Arrangement.spacedBy(if (length > 6) 5.dp else 8.dp)) {
                    repeat(length) { i ->
                        val bad = error != null && value.isEmpty()
                        val back by animateColorAsState(if (bad) c.errorContainer else if (i < value.length) c.primaryContainer else c.surfaceContainerHigh, label = "cell")
                        val line by animateColorAsState(if (i == value.length && !bad) c.primary else c.primary.copy(alpha = 0f), label = "line")
                        Box(Modifier.weight(1f).height(68.dp).clip(card(20)).background(back).border(2.dp, line, card(20)), Alignment.Center) {
                            AnimatedContent(value.getOrNull(i), transitionSpec = { (scaleIn(spring(0.55f, 600f), 0.3f) + fadeIn()) togetherWith (scaleOut() + fadeOut()) }, label = "digit") { d ->
                                Text(d?.toString().orEmpty(), style = MaterialTheme.typography.headlineMedium, color = c.onPrimaryContainer)
                            }
                        }
                    }
                }
            })
        }
        Wrong(error)
        Box(Modifier.padding(start = 8.dp, top = 8.dp).heightIn(min = 48.dp), Alignment.CenterStart) {
            if (busy) Text("Проверяю…", Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant) else resend?.invoke()
        }
    }
}

/** Шаг с одним полем и обычной клавиатурой. */
@Composable
private fun FieldPage(icon: ImageVector, title: String, text: String, label: String, hint: String, type: KeyboardType, busy: Boolean, error: String?, onSubmit: (String) -> Unit) {
    var value by remember { mutableStateOf("") }
    var missing by remember { mutableIntStateOf(0) }
    val focus = remember { FocusRequester() }
    val shake = rememberShake(error, missing)
    LaunchedEffect(Unit) { if (!Demo.on) { delay(300); runCatching { focus.requestFocus() } } }
    val submit: () -> Unit = { if (value.isBlank()) { missing++ } else if (!busy) onSubmit(if (type == KeyboardType.Password) value else value.trim()) }
    Page("Дальше", busy, onNext = submit) {
        Sign(icon)
        Words(title, text)
        Spacer(Modifier.height(24.dp))
        Line(value, label, hint, type, error != null, Modifier.shaken(shake), focus, submit) { value = it }
        Wrong(error)
    }
}

@Composable
private fun Line(value: String, label: String, hint: String, type: KeyboardType, wrong: Boolean, modifier: Modifier = Modifier, focus: FocusRequester = remember { FocusRequester() }, onDone: (() -> Unit)? = null, onChange: (String) -> Unit) {
    val c = MaterialTheme.colorScheme
    var focused by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf(false) }
    val secret = type == KeyboardType.Password
    Frame(label, focused, wrong, modifier) {
        Box(Modifier.weight(1f), Alignment.CenterStart) {
            if (value.isEmpty() && hint.isNotEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge, color = c.onSurfaceVariant.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicTextField(value, onChange, Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged { focused = it.isFocused }.semantics { contentDescription = label }, singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = c.onSurface), cursorBrush = SolidColor(c.primary),
                visualTransformation = if (secret && !open) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(keyboardType = type, imeAction = if (onDone != null) ImeAction.Done else ImeAction.Next),
                keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }))
        }
        if (secret) IconButton({ open = !open }) { Icon(if (open) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, if (open) "Скрыть" else "Показать", tint = c.onSurfaceVariant) }
    }
}

/** Другой способ получить код. Telegram разрешает его не сразу. */
@Composable
private fun Resend(info: TdApi.AuthenticationCodeInfo, onClick: () -> Unit) {
    var left by remember(info) { mutableIntStateOf(info.timeout) }
    LaunchedEffect(info) { while (left > 0) { delay(1000); left-- } }
    val how = when (info.nextType) {
        is TdApi.AuthenticationCodeTypeSms -> "Прислать код в SMS"
        is TdApi.AuthenticationCodeTypeCall, is TdApi.AuthenticationCodeTypeMissedCall, is TdApi.AuthenticationCodeTypeFlashCall -> "Получить код звонком"
        else -> "Получить код другим способом"
    }
    if (left <= 0) TextButton(onClick) { Text(how) }
    else Text("$how можно через ${left / 60}:${(left % 60).toString().padStart(2, '0')}", Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Список стран с поиском по названию и коду. */
@Composable
private fun CountryScreen(phone: PhoneInput, close: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val sorted = remember { Collator.getInstance(Locale("ru")).let { by -> phone.phones.all.sortedWith { a, b -> by.compare(a.name, b.name) } } }
    val words = query.trim().removePrefix("+")
    val shown = remember(words) { if (words.isEmpty()) sorted else sorted.filter { it.name.contains(words, true) || it.code.startsWith(words) || it.iso.equals(words, true) } }
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        Header("Страна", close)
        SearchField(query, "Название или код", Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) { query = it }
        LazyColumn(Modifier.fillMaxSize()) {
            itemsIndexed(shown, { _, it -> it.iso }) { i, country ->
                val letter = country.name.first()
                if (words.isEmpty() && (i == 0 || shown[i - 1].name.first() != letter)) Text(letter.toString(), Modifier.padding(start = 20.dp, top = 16.dp, bottom = 4.dp), style = MaterialTheme.typography.titleSmall, color = c.primary)
                Row(Modifier.fillMaxWidth().clickable { phone.choose(country); close() }.padding(horizontal = 20.dp, vertical = 13.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                    Text(country.flag, style = MaterialTheme.typography.titleLarge)
                    Text(country.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Text("+${country.code}", style = MaterialTheme.typography.bodyLarge, color = c.primary)
                }
            }
        }
        if (shown.isEmpty()) Text("Ничего не нашлось", Modifier.padding(20.dp), color = c.onSurfaceVariant)
    }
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
    var missing by remember { mutableIntStateOf(0) }
    val okId = id.trim().toIntOrNull()?.takeIf { it > 1 }
    val okHash = hash.trim().lowercase().takeIf { it.matches(Regex("[0-9a-f]{32}")) }
    val save: () -> Unit = { if (okId != null && okHash != null) onSave(okId, okHash) else { missing++ } }
    val shake = rememberShake(error, missing)
    val others = accounts.filter { it.id != current && it.hasApi }.distinctBy { it.apiId }
    Page("Сохранить", onNext = save) {
        Words("Ключи Telegram", "С ними прога ходит в Telegram от твоего имени. Вписать нужно один раз, хранятся только на этом телефоне")
        Spacer(Modifier.height(20.dp))
        Column(Modifier.shaken(shake), Arrangement.spacedBy(8.dp)) {
            Line(id, "api_id", "Только цифры", KeyboardType.Number, missing > 0 && okId == null) { id = it }
            Line(hash, "api_hash", "32 символа: цифры и буквы a–f", KeyboardType.Ascii, missing > 0 && okHash == null, onDone = save) { hash = it }
        }
        Wrong(error)
        Spacer(Modifier.height(16.dp))
        others.forEachIndexed { i, other ->
            GroupRow(i, others.size + 1, "Взять как у «${other.label}»", "api_id ${other.apiId}", onClick = { id = other.apiId.toString(); hash = other.apiHash }, leading = { Badge(Icons.Rounded.Key) })
        }
        GroupRow(others.size, others.size + 1, "Где взять ключи", "Откроется my.telegram.org", onClick = { context.openLink("https://my.telegram.org/apps") }, leading = { Badge(Icons.Rounded.QuestionMark) })
    }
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
