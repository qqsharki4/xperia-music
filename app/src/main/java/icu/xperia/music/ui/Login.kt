package icu.xperia.music.ui

import android.content.Context
import android.telephony.TelephonyManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MoveUp
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.google.android.gms.auth.api.identity.GetPhoneNumberHintIntentRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailabilityLight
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

private enum class Stage { PHONE, CODE, PASSWORD, QR, EMAIL, EMAIL_CODE, NOBODY, UNKNOWN }

/**
 * close: вход открыт поверх приложения, и с первого шага его уводят жестом, как любой экран. onFirst: на первом ли он шаге.
 * Вход в аккаунт: расположение, размеры и поведение как в exteraGram. Части окна лежат в LoginParts.kt.
 */
@Composable
fun LoginScreen(state: TdApi.AuthorizationState, close: (() -> Unit)? = null, onFirst: (Boolean) -> Unit = {}) {
    val td = LocalTd.current
    val accounts by Accounts.list.collectAsState()
    val account = accounts.find { it.id == td.accountId } ?: return
    val context = LocalContext.current
    val c = ink()
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var changePhone by remember(state) { mutableStateOf(false) }
    var over by remember { mutableStateOf("") } // экран поверх: proxy или country
    var menu by remember { mutableStateOf(false) }
    var keys by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    var forgot by remember { mutableStateOf(false) }
    var missing by remember { mutableIntStateOf(0) } // сколько раз нажали «дальше» с пустым полем
    var waiting by remember { mutableStateOf<TdApi.Function<TdApi.Ok>?>(null) } // отправится, как только примутся ключи
    var line by remember { mutableStateOf("") } // пароль или почта
    val phone = remember { PhoneInput(context) }
    val paramsError by td.paramsError.collectAsState()
    val scope = rememberCoroutineScope()

    fun run(function: TdApi.Function<TdApi.Ok>) {
        if (busy) return
        error = null
        busy = true
        scope.launch {
            try { td.send(function) } catch (e: Exception) { error = e.human() } finally { busy = false }
        }
    }
    /** Первый шаг: без ключей Telegram не ответит, поэтому сначала спросить их. */
    fun first(function: TdApi.Function<TdApi.Ok>) {
        if (state !is TdApi.AuthorizationStateWaitTdlibParameters) return run(function)
        waiting = function
        if (!account.hasApi || paramsError != null) keys = true
    }
    LaunchedEffect(state) {
        error = null; busy = false; line = ""
        if (state is TdApi.AuthorizationStateWaitPhoneNumber) waiting?.let { waiting = null; run(it) }
    }
    LaunchedEffect(paramsError) { if (paramsError != null) keys = true }

    val stage = when {
        state is TdApi.AuthorizationStateWaitTdlibParameters || state is TdApi.AuthorizationStateWaitPhoneNumber || changePhone -> Stage.PHONE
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
        // Номер можно ввести заново, не начиная вход сначала
        stage in setOf(Stage.CODE, Stage.PASSWORD, Stage.EMAIL, Stage.EMAIL_CODE, Stage.NOBODY) -> { -> error = null; changePhone = true }
        stage == Stage.QR || stage == Stage.UNKNOWN -> { -> td.post(TdApi.LogOut()) }
        close != null -> close
        other != null -> { -> Accounts.backToSettings = true; Accounts.switchTo(other.id); td.remove() }
        else -> null
    }
    val gesture = rememberBack(back != null && !(close != null && stage == Stage.PHONE) && over.isEmpty() && !asking && !menu) { back?.invoke() }
    SideEffect { onFirst(stage == Stage.PHONE && over.isEmpty() && !asking && !menu) }
    BackHandler(asking || menu) { asking = false; menu = false }

    val codeLength = when (state) {
        is TdApi.AuthorizationStateWaitCode -> lengthOf(state.codeInfo.type)
        is TdApi.AuthorizationStateWaitEmailCode -> state.codeInfo?.length ?: 0
        else -> 0
    }
    val byLetters = stage in setOf(Stage.CODE, Stage.EMAIL_CODE) && codeLength !in 3..8 // код из букв или неизвестной длины
    val pad = stage == Stage.PHONE || stage in setOf(Stage.CODE, Stage.EMAIL_CODE) && !byLetters
    val typing = remember(stage, state) { CodeInput(codeLength) }
    typing.onFull = { run(if (stage == Stage.EMAIL_CODE) TdApi.CheckAuthenticationEmailCode(TdApi.EmailAddressAuthenticationCode(it)) else TdApi.CheckAuthenticationCode(it)) }
    fun next() {
        when (stage) {
            Stage.PHONE -> if (asking) {
                asking = false
                first(TdApi.SetAuthenticationPhoneNumber(phone.full, null))
            } else if (phone.ready) asking = true else missing++
            else -> if (line.isBlank()) missing++ else run(when (stage) {
                Stage.PASSWORD -> TdApi.CheckAuthenticationPassword(line)
                Stage.EMAIL -> TdApi.SetAuthenticationEmailAddress(line.trim())
                Stage.EMAIL_CODE -> TdApi.CheckAuthenticationEmailCode(TdApi.EmailAddressAuthenticationCode(line.trim()))
                else -> TdApi.CheckAuthenticationCode(line.trim())
            })
        }
    }

    val routes = remember { mutableStateListOf<Route>() }
    val sure by animateFloatAsState(if (asking) 1f else 0f, tween(250, easing = FastOutSlowInEasing), label = "sure")
    CompositionLocalProvider(LocalRoutes provides routes) { Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().under { routes.firstOrNull() }.background(c.back).follow(gesture)) {
            Column(Modifier.fillMaxSize().then(if (sure > 0f) Modifier.blur((sure * 14).dp) else Modifier).systemBarsPadding().imePadding()) {
                AnimatedContent(stage to state, Modifier.weight(1f).clipToBounds(), contentKey = { it.first }, transitionSpec = {
                    val d = if (targetState.first.ordinal >= initialState.first.ordinal) 1 else -1
                    val move = tween<IntOffset>(300, easing = SpeedUpSlowDown)
                    slideInHorizontally(move) { it * d } togetherWith slideOutHorizontally(move) { -it * d } using null
                }, label = "stage") { (step, now) ->
                    when (step) {
                        Stage.PHONE -> PhonePage(phone, missing) { over = "country" }
                        Stage.CODE -> (now as? TdApi.AuthorizationStateWaitCode)?.codeInfo?.let { info ->
                            val number = phone.pretty(info.phoneNumber)
                            val type = info.type
                            val (title, text) = when (type) {
                                is TdApi.AuthenticationCodeTypeTelegramMessage -> "Проверьте сообщения в Telegram" to "Мы отправили код в приложение **Telegram** на другом Вашем устройстве."
                                is TdApi.AuthenticationCodeTypeCall -> "Введите код" to "Мы звоним на номер **$number**, чтобы продиктовать код."
                                is TdApi.AuthenticationCodeTypeMissedCall -> "Введите код" to "Вам позвонят с номера **${type.phoneNumberPrefix}…** Код это его последние цифры."
                                is TdApi.AuthenticationCodeTypeFragment -> "Введите код" to "Получите код для **$number** в разделе Anonymous Numbers платформы Fragment."
                                else -> "Введите код" to "Мы отправили SMS с кодом проверки на Ваш телефон **$number**."
                            }
                            CodePage(if (type is TdApi.AuthenticationCodeTypeTelegramMessage) Picture.LAPTOP else Picture.SMS, title, text, typing.takeIf { !byLetters }, line, missing, busy, error, { line = it }, ::next, { error = null }) {
                                if (info.nextType != null) Resend(info) { run(TdApi.ResendAuthenticationCode(TdApi.ResendCodeReasonUserRequest())) }
                            }
                        }
                        Stage.PASSWORD -> {
                            val hint = (now as? TdApi.AuthorizationStateWaitPassword)?.passwordHint.orEmpty()
                            FieldPage(Picture.LOCK, "Пароль", "Ваш аккаунт дополнительно защищён облачным паролем.", "Введите пароль", hint, KeyboardType.Password, line, missing, error, { line = it }, ::next) {
                                Text("Забыли пароль?", Modifier.align(Alignment.BottomStart).padding(bottom = 16.dp).height(56.dp).clickable(remember { MutableInteractionSource() }, null) { forgot = true }.padding(horizontal = 16.dp).wrapContentHeight(), style = words(15, c.link))
                            }
                        }
                        Stage.QR -> (now as? TdApi.AuthorizationStateWaitOtherDeviceConfirmation)?.let { s ->
                            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, top = 46.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                                Title("Вход по QR-коду", 16.dp)
                                Text("Используйте другое устройство, чтобы отсканировать этот QR-код.", Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp), style = words(14, c.gray, align = TextAlign.Center))
                                Box(Modifier.padding(30.dp)) { Qr(s.link) }
                            }
                        }
                        Stage.EMAIL -> FieldPage(Picture.MAIL, "Укажите почту для входа", "Вы будете получать коды для входа в Telegram на адрес электронной почты, а не через SMS.", "Адрес электронной почты", "", KeyboardType.Email, line, missing, error, { line = it }, ::next)
                        Stage.EMAIL_CODE -> {
                            val to = (now as? TdApi.AuthorizationStateWaitEmailCode)?.codeInfo?.emailAddressPattern.orEmpty()
                            CodePage(Picture.MAIL, "Проверьте почту", "Введите код, который пришёл на электронную почту $to.", typing.takeIf { !byLetters }, line, missing, busy, error, { line = it }, ::next, { error = null }) {}
                        }
                        Stage.NOBODY -> Notice("Аккаунта нет", "На этом номере нет Telegram. Создайте аккаунт в обычном приложении и вернитесь сюда.")
                        Stage.UNKNOWN -> Notice("Не получилось", "Telegram просит шаг, которого здесь нет. Вернитесь назад и попробуйте войти по QR-коду.")
                    }
                }
                AnimatedVisibility(pad, enter = expandVertically(tween(300), Alignment.Top), exit = shrinkVertically(tween(300), Alignment.Top)) {
                    if (stage == Stage.PHONE || typing.length == 0) Keypad(phone::press, phone::erase) else Keypad({ if (!busy) typing.press(it) }) { if (!busy) typing.erase() }
                }
            }
            if (sure > 0f) Box(Modifier.fillMaxSize().graphicsLayer { alpha = sure }.background(Color(0x40000000)).pointerInput(Unit) { detectTapGestures { asking = false } })
            Box(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
                if (back != null) Corner(Icons.AutoMirrored.Rounded.ArrowBack, "Назад", Modifier.padding(16.dp).graphicsLayer { alpha = 1 - sure }) { back() }
                if (stage == Stage.PHONE) Corner(Icons.Rounded.MoreVert, "Другие параметры", Modifier.align(Alignment.TopEnd).padding(16.dp).graphicsLayer { alpha = 1 - sure }) { menu = true }
                val low by animateDpAsState(if (pad) 240.dp else 14.dp, tween(300), label = "low")
                if (sure > 0f) Sure(phone.shown, sure, Modifier.align(Alignment.BottomCenter).padding(bottom = low + 88.dp), { asking = false }, ::next)
                Fab(stage in setOf(Stage.PHONE, Stage.PASSWORD, Stage.EMAIL) || byLetters, sure, busy || waiting != null && !keys, Modifier.align(Alignment.BottomEnd).padding(end = 20.dp, bottom = low), ::next)
                CornerMenu(menu, { menu = false }, Modifier.align(Alignment.TopEnd).padding(top = 4.dp, end = 4.dp), listOf(
                    Triple(Icons.Outlined.Shield, "Настройки прокси") { over = "proxy" },
                    Triple(Icons.Rounded.QrCode2, "Вход по QR-коду") { first(TdApi.RequestQrCodeAuthentication(longArrayOf())) },
                    Triple(Icons.Outlined.Key, "Ключи Telegram API") { keys = true },
                ) + if (accounts.none { it.name.isNotEmpty() }) listOf(Triple(Icons.Rounded.MoveUp, "Перенести из файла") { over = "move" }) else emptyList(
                ), proxyState())
            }
        }
        if (over.isNotEmpty()) Layer(onClosed = { over = "" }) { close ->
            if (over == "proxy") ProxyScreen(close) else if (over == "move") MoveScreen(false, close) else CountryScreen(phone, close)
        }
    } }
    if (keys) KeysDialog(paramsError, { keys = false; waiting = null }) { id, hash -> keys = false; td.setApi(id, hash) }
    if (forgot) Ask("Забыли пароль?", "Сбросить облачный пароль можно в обычном Telegram: на экране пароля нажмите «Забыли пароль?». Потом войдите сюда с новым.", { forgot = false }) { Word("Понятно") { forgot = false } }
    // Неверные код и пароль видно по полю, остальное показывается окошком
    val shownInPlace = stage == Stage.PASSWORD && error == "Неверный пароль" || stage in setOf(Stage.CODE, Stage.EMAIL_CODE) && !byLetters
    val text = error
    if (text != null && !shownInPlace) Ask("Telegram", text, { error = null }) { Word("ОК") { error = null } }
}

private fun lengthOf(type: TdApi.AuthenticationCodeType) = when (type) {
    is TdApi.AuthenticationCodeTypeTelegramMessage -> type.length
    is TdApi.AuthenticationCodeTypeSms -> type.length
    is TdApi.AuthenticationCodeTypeCall -> type.length
    is TdApi.AuthenticationCodeTypeMissedCall -> type.length
    is TdApi.AuthenticationCodeTypeFragment -> type.length
    else -> 0
}

@Composable
private fun proxyState(): String? {
    val now by LocalTd.current.connection.collectAsState()
    return if (now is TdApi.ConnectionStateConnectingToProxy) "Подключение…" else null
}

/** Цифры кода. Последняя сразу отправляет его. */
private class CodeInput(val length: Int) {
    var value by mutableStateOf("")
    var onFull: (String) -> Unit = {}
    fun press(d: Char) { type(value + d) }
    fun erase() { value = value.dropLast(1) }
    fun type(text: String) {
        val digits = text.filter { it.isDigit() }.take(length)
        if (digits == value) return
        value = digits
        if (digits.length == length) onFull(digits)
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
    fun whole(digits: String) {
        val (c, rest) = phones.split(digits) ?: run { code = end(digits.take(3)); country = null; return }
        country = c; code = end(c.code); number = end(rest); toNumber++
    }

    private fun end(text: String) = TextFieldValue(text, TextRange(text.length))

    fun pretty(full: String): String {
        val digits = full.filter { it.isDigit() }
        val (c, rest) = phones.split(digits) ?: return "+$digits"
        return "+${c.code} ${Phones.format(rest, c.mask)}"
    }

    var onCode by mutableStateOf(false) // курсор в коде страны
    var toCode by mutableIntStateOf(0)
    val full get() = "+${code.text}${number.text}"
    val shown get() = "+${code.text} ${Phones.format(number.text, country?.mask.orEmpty())}"
    val ready get() = code.text.isNotEmpty() && number.text.length >= 4

    fun press(d: Char) { if (onCode) typeCode(code.plus(d)) else typeNumber(number.plus(d)) }
    fun erase() {
        if (onCode) typeCode(code.minus())
        else if (number.text.isEmpty()) { toCode++; typeCode(code.minus()) }
        else typeNumber(number.minus())
    }
}

private fun TextFieldValue.plus(d: Char) = TextFieldValue(text.replaceRange(selection.min, selection.max, d.toString()), TextRange(selection.min + 1))
private fun TextFieldValue.minus() = when {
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

@Composable
private fun PhonePage(phone: PhoneInput, missing: Int, onCountry: () -> Unit) {
    val c = ink()
    val codeFocus = remember { FocusRequester() }
    val numberFocus = remember { FocusRequester() }
    var onNumber by remember { mutableStateOf(false) }
    LaunchedEffect(phone.toNumber) { runCatching { (if (phone.code.text.isEmpty()) codeFocus else numberFocus).requestFocus() } }
    LaunchedEffect(phone.toCode) { if (phone.toCode > 0) runCatching { codeFocus.requestFocus() } }
    val shake = rememberShake(missing)
    val hint = rememberNumberHint(phone::whole)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(start = 18.dp, end = 18.dp, top = 46.dp), Arrangement.Center) {
            Title("Номер телефона")
            Text("Проверьте код страны и введите свой номер телефона.", Modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, top = 8.dp), style = words(14, c.gray, align = TextAlign.Center))
            val now = phone.country
            val name = now?.let { "${it.flag} ${it.name}" } ?: if (phone.code.text.isEmpty()) "" else "Некорректный код страны"
            Frame("Страна", false, name.isNotEmpty(), false, Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 14.dp), quiet = true, onClick = onCountry) {
                AnimatedContent(name, Modifier.weight(1f).padding(horizontal = 16.dp), transitionSpec = { (fadeIn(tween(150)) + slideInVertically { it / 3 }) togetherWith (fadeOut(tween(150)) + slideOutVertically { -it / 3 }) }, label = "country") {
                    Text(it, Modifier.fillMaxWidth(), style = words(16, c.text), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Выбрать страну", Modifier.padding(end = 14.dp).size(24.dp), c.hint)
            }
            Frame("Номер телефона", phone.onCode || onNumber, true, false, Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp).shaken(shake)) {
                val style = words(16, c.text)
                Spacer(Modifier.width(16.dp))
                NoKeyboard {
                    Text("+", style = style)
                    BasicTextField(phone.code, phone::typeCode, Modifier.width(46.dp).padding(start = 1.dp).focusRequester(codeFocus).onFocusChanged { phone.onCode = it.isFocused }.semantics { contentDescription = "Код страны" },
                        singleLine = true, textStyle = style, cursorBrush = SolidColor(c.active))
                    Box(Modifier.padding(start = 4.dp, end = 12.dp).size(0.7.dp, 20.dp).background(c.field))
                    val mask = now?.mask.orEmpty()
                    BasicTextField(phone.number, phone::typeNumber, Modifier.weight(1f).focusRequester(numberFocus).onFocusChanged { onNumber = it.isFocused }.semantics { contentDescription = "Номер ${phone.shown}" },
                        singleLine = true, textStyle = style, cursorBrush = SolidColor(c.active), visualTransformation = remember(mask, c.hint) { PhoneLook(mask, c.hint) })
                }
                if (hint != null) Icon(Icons.Outlined.Phone, "Номер из телефона", Modifier.padding(end = 8.dp).size(36.dp).clickable(remember { MutableInteractionSource() }, ripple(false, 18.dp), onClick = hint).padding(6.dp), c.hint)
                else Spacer(Modifier.width(16.dp))
            }
            Spacer(Modifier.height(72.dp))
        }
    }
}

/** Номера сим-карт предлагает сам Android (через сервисы Google). Без них кнопки нет. */
@Composable
private fun rememberNumberHint(onNumber: (String) -> Unit): (() -> Unit)? {
    val context = LocalContext.current
    val has = remember { runCatching { GoogleApiAvailabilityLight.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS }.getOrDefault(false) }
    val picked = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        runCatching { Identity.getSignInClient(context).getPhoneNumberFromIntent(result.data) }.getOrNull()?.let { n -> onNumber(n.filter { it.isDigit() }) }
    }
    if (!has) return null
    return {
        Identity.getSignInClient(context).getPhoneNumberHintIntent(GetPhoneNumberHintIntentRequest.builder().build())
            .addOnSuccessListener { runCatching { picked.launch(IntentSenderRequest.Builder(it.intentSender).build()) } }
    }
}

/** Слова между двойными звёздочками жирные. */
private fun strong(text: String) = buildAnnotatedString {
    text.split("**").forEachIndexed { i, part -> if (i % 2 == 1) withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(part) } else append(part) }
}

@Composable
private fun CodePage(
    picture: Picture, title: String, text: String, code: CodeInput?, line: String, missing: Int, busy: Boolean, error: String?,
    onLine: (String) -> Unit, onNext: () -> Unit, onSeen: () -> Unit, bottom: @Composable () -> Unit,
) {
    val c = ink()
    val shake = rememberShake(error, missing)
    val focus = remember { FocusRequester() }
    var bad by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (code != null || !Demo.on) runCatching { focus.requestFocus() } }
    LaunchedEffect(error) { if (error != null && code != null) { bad = true; delay(500); code.value = ""; delay(if (error == "Неверный код") 2000 else 7000); onSeen() }; bad = false }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, top = 30.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        when (picture) {
            Picture.LAPTOP -> { Box(Modifier.padding(top = 16.dp).height(86.dp).wrapContentHeight(Alignment.Top, true).offset(y = (-24).dp)) { Drawn(picture, 128.dp) }; Title(title, 18.dp) }
            Picture.SMS -> { Drawn(picture, 64.dp, Modifier.padding(top = 16.dp)); Title(title, 18.dp) }
            else -> { Drawn(picture, 120.dp); Title(title, 16.dp) }
        }
        Text(strong(text), Modifier.padding(top = if (picture == Picture.MAIL) 8.dp else 17.dp).padding(horizontal = 12.dp), style = words(14, c.gray, align = TextAlign.Center))
        if (code != null) Box(Modifier.padding(top = 32.dp).shaken(shake)) {
            NoKeyboard {
                BasicTextField(TextFieldValue(code.value, TextRange(code.value.length)), { if (!busy) code.type(it.text) }, Modifier.focusRequester(focus).semantics { contentDescription = "Код" }, singleLine = true, decorationBox = { _ ->
                    Row(horizontalArrangement = Arrangement.spacedBy(if (code.length > 7) 5.dp else 7.dp)) { repeat(code.length) { i -> Cell(code.value.getOrNull(i), i == code.value.length.coerceAtMost(code.length - 1), bad) } }
                })
            }
        } else Field("Код", "", KeyboardType.Text, line, false, Modifier.padding(start = 16.dp, end = 16.dp, top = 32.dp).shaken(shake), focus, onNext, onLine)
        Spacer(Modifier.height(24.dp))
        // Под полем: ошибка или другой способ получить код
        AnimatedContent(if (code != null) error else null, transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(180)) }, label = "under") { e ->
            if (e == null) bottom() else Text(if (e == "Неверный код") "Неверный код. Попробуйте ещё раз." else e, Modifier.padding(vertical = 8.dp), style = words(15, c.error, align = TextAlign.Center))
        }
    }
}

/** Шаг с одним полем и обычной клавиатурой. */
@Composable
private fun FieldPage(
    picture: Picture, title: String, text: String, label: String, hint: String, type: KeyboardType, value: String, missing: Int, error: String?,
    onChange: (String) -> Unit, onNext: () -> Unit, extra: @Composable BoxScope.() -> Unit = {},
) {
    val c = ink()
    val focus = remember { FocusRequester() }
    val shake = rememberShake(error, missing)
    LaunchedEffect(Unit) { if (!Demo.on) { delay(300); runCatching { focus.requestFocus() } } }
    Box(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 30.dp, bottom = 80.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Drawn(picture, 120.dp)
            Title(title, 16.dp)
            Text(text, Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp), style = words(14, c.gray, align = TextAlign.Center))
            Field(label, hint, type, value, error != null, Modifier.padding(start = 16.dp, end = 16.dp, top = 32.dp).shaken(shake), focus, onNext, onChange)
        }
        extra()
    }
}

@Composable
private fun Field(label: String, hint: String, type: KeyboardType, value: String, wrong: Boolean, modifier: Modifier, focus: FocusRequester = remember { FocusRequester() }, onDone: (() -> Unit)?, onChange: (String) -> Unit) {
    val c = ink()
    var focused by remember { mutableStateOf(false) }
    Frame(label, focused, focused || value.isNotEmpty() || hint.isNotEmpty(), wrong, modifier) {
        Box(Modifier.weight(1f).padding(horizontal = 16.dp), Alignment.CenterStart) {
            if (value.isEmpty() && hint.isNotEmpty()) Text(hint, style = words(17, c.hint), maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicTextField(value, onChange, Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged { focused = it.isFocused }.semantics { contentDescription = label }, singleLine = true,
                textStyle = words(17, c.text), cursorBrush = SolidColor(c.active),
                visualTransformation = if (type == KeyboardType.Password) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(keyboardType = type, imeAction = if (onDone != null) ImeAction.Done else ImeAction.Next),
                keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }))
        }
    }
}

@Composable
private fun Notice(title: String, text: String) = Column(Modifier.fillMaxSize().padding(horizontal = 18.dp), Arrangement.Center, Alignment.CenterHorizontally) {
    Title(title)
    Text(text, Modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp), style = words(14, ink().gray, align = TextAlign.Center))
}

/** Другой способ получить код. Telegram разрешает его не сразу. */
@Composable
private fun Resend(info: TdApi.AuthenticationCodeInfo, onClick: () -> Unit) {
    val c = ink()
    var left by remember(info) { mutableIntStateOf(info.timeout) }
    LaunchedEffect(info) { while (left > 0) { delay(1000); left-- } }
    val (soon, now) = when (info.nextType) {
        is TdApi.AuthenticationCodeTypeSms -> "Вы сможете запросить SMS через" to "Отправить код через SMS"
        is TdApi.AuthenticationCodeTypeCall, is TdApi.AuthenticationCodeTypeMissedCall, is TdApi.AuthenticationCodeTypeFlashCall -> "Вы можете запросить звонок с кодом через" to "Получить код звонком"
        else -> "Другой способ получить код появится через" to "Получить код другим способом"
    }
    val space = Modifier.padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 16.dp)
    if (left <= 0) Text(now, Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).then(space), style = words(15, c.link, align = TextAlign.Center))
    else Text("$soon ${left / 60}:${(left % 60).toString().padStart(2, '0')}", space, style = words(15, c.gray, align = TextAlign.Center))
}

/** Список стран: поиск открывается лупой прямо в шапке, справа ползунок с буквами. */
@Composable
private fun CountryScreen(phone: PhoneInput, close: () -> Unit) {
    val c = ink()
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val sorted = remember { Collator.getInstance(Locale("ru")).let { by -> phone.phones.all.sortedWith { a, b -> by.compare(a.name, b.name) } } }
    val asked = query.trim().removePrefix("+")
    val shown = remember(asked) { if (asked.isEmpty()) sorted else sorted.filter { it.name.contains(asked, true) || it.code.startsWith(asked) || it.iso.equals(asked, true) } }
    BackHandler(searching) { searching = false; query = "" }
    LaunchedEffect(asked) { list.scrollToItem(0) }
    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ if (searching) { searching = false; query = "" } else close() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Назад", tint = c.text) }
            if (searching) {
                LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
                Box(Modifier.weight(1f).padding(start = 20.dp), Alignment.CenterStart) {
                    if (query.isEmpty()) Text("Поиск", style = words(18, c.hint))
                    BasicTextField(query, { query = it }, Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = "Поиск" }, singleLine = true, textStyle = words(18, c.text), cursorBrush = SolidColor(c.text))
                }
                if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Rounded.Close, "Очистить", tint = c.text) }
            } else {
                Text("Выберите страну", Modifier.weight(1f).padding(start = 20.dp), style = words(20, c.text, true))
                IconButton({ searching = true }) { Icon(Icons.Rounded.Search, "Поиск", tint = c.text) }
            }
        }
        Box(Modifier.weight(1f)) {
            LazyColumn(Modifier.fillMaxSize(), list) {
                itemsIndexed(shown, { _, it -> it.iso }) { i, country ->
                    if (asked.isEmpty() && i > 0 && shown[i - 1].name.first() != country.name.first()) Box(Modifier.padding(24.dp, 8.dp).fillMaxWidth().height(0.7.dp).background(c.field.copy(alpha = 0.5f)))
                    Row(Modifier.fillMaxWidth().clickable { phone.choose(country); close() }.height(50.dp).padding(start = 21.dp, end = 21.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                        Text("${country.flag} ${country.name}", Modifier.weight(1f), style = words(16, c.text), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("+${country.code}", style = words(16, c.active))
                    }
                }
            }
            if (shown.isEmpty()) Text("Ничего не найдено", Modifier.align(Alignment.Center), style = words(16, c.hint))
            else if (asked.isEmpty()) Letters(Modifier.align(Alignment.CenterEnd), {
                val info = list.layoutInfo
                val last = (info.totalItemsCount - info.visibleItemsInfo.size).coerceAtLeast(1)
                list.firstVisibleItemIndex.toFloat() / last
            }, { shown.getOrNull(list.firstVisibleItemIndex)?.name?.take(1).orEmpty() }) { to ->
                scope.launch { list.scrollToItem((to * (shown.size - list.layoutInfo.visibleItemsInfo.size)).toInt().coerceIn(0, shown.size - 1)) }
            }
        }
    }
}

/** Свои ключи Telegram: окошко поверх входа. */
@Composable
private fun KeysDialog(error: String?, onClose: () -> Unit, onSave: (Int, String) -> Unit) {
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
    val shake = rememberShake(missing)
    Ask("Ключи Telegram API", "Для входа нужны свои api_id и api_hash. Создайте приложение на my.telegram.org и вставьте оба значения сюда. Они хранятся только на этом устройстве.", onClose, {
        Column(Modifier.padding(horizontal = 24.dp).shaken(shake), Arrangement.spacedBy(12.dp)) {
            Field("api_id", "", KeyboardType.Number, id, missing > 0 && okId == null, Modifier, onDone = null) { id = it }
            Field("api_hash", "", KeyboardType.Ascii, hash, missing > 0 && okHash == null, Modifier, onDone = save) { hash = it }
        }
        if (error != null) Text(error, Modifier.padding(start = 24.dp, end = 24.dp, top = 10.dp), style = words(14, ink().error))
    }) {
        Word("Получить") { context.openLink("https://my.telegram.org/apps") }
        Spacer(Modifier.weight(1f))
        Word("Отмена", onClick = onClose)
        Word("Сохранить", onClick = save)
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

/** Цифра в кружке. */
@Composable
internal fun Bubble(text: String) {
    val c = MaterialTheme.colorScheme
    Box(Modifier.size(32.dp).clip(CircleShape).background(c.primaryContainer), Alignment.Center) { Text(text, color = c.onPrimaryContainer, style = MaterialTheme.typography.titleSmall) }
}
