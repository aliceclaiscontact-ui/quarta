package com.quarta.app

import android.app.Activity
import android.Manifest
import android.content.ContentUris
import android.os.Build
import android.provider.MediaStore
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.ui.text.style.TextAlign
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.widget.MediaController
import androidx.compose.foundation.clickable
import com.quarta.app.data.ChatAttachment
import com.quarta.app.data.CloudinaryImageUploader
import android.content.ContextWrapper
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.ui.viewinterop.AndroidView
import android.widget.VideoView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.quarta.app.data.AccountRepository
import com.quarta.app.data.CacheCleaner
import com.quarta.app.data.ChatItem
import com.quarta.app.data.ChatMessage
import com.quarta.app.data.ChatRepository
import com.quarta.app.data.DecryptedMessage
import com.quarta.app.data.QuartaProfile
import com.quarta.app.data.QuartaSession
import com.quarta.app.data.UserSearchResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private object QuartaThemeState {
    var mode by mutableStateOf("dark")
    var palette by mutableStateOf("violet")
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private val QUARTA_PALETTE_COLORS = mapOf(
    "violet" to Color(0xFFB9ACFF),
    "ocean" to Color(0xFF7FD2E6),
    "emerald" to Color(0xFF83D9B6),
    "rose" to Color(0xFFE8A2C8),
    "amber" to Color(0xFFF1C57C),
    "crimson" to Color(0xFFEA8F9D),
    "cyan" to Color(0xFF70D6E9),
    "indigo" to Color(0xFF9FA8FF),
    "lime" to Color(0xFFB8D973),
    "sakura" to Color(0xFFF1AFD1)
)


class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { QuartaTheme { QuartaRoot() } }
    }
}

@Composable
private fun QuartaTheme(content: @Composable () -> Unit) {
    val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
    val dark = when (QuartaThemeState.mode) {
        "light" -> false
        "system" -> systemDark
        else -> true
    }
    val primary = QUARTA_PALETTE_COLORS[QuartaThemeState.palette] ?: QUARTA_PALETTE_COLORS.getValue("violet")
    val view = LocalView.current
    SideEffect {
        val window = view.context.findActivity()?.window
        if (window != null) {
            WindowCompat.setDecorFitsSystemWindows(window, false)
            window.statusBarColor = AndroidColor.TRANSPARENT
            window.navigationBarColor = AndroidColor.TRANSPARENT
            WindowInsetsControllerCompat(window, window.decorView).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    val colors = if (dark) {
        darkColorScheme(
            primary = primary,
            onPrimary = Color(0xFF241A3F),
            primaryContainer = primary.copy(alpha = 0.24f),
            onPrimaryContainer = Color(0xFFF5F0FF),
            secondary = primary.copy(alpha = 0.78f),
            background = Color(0xFF111018),
            surface = Color(0xFF1B1924),
            surfaceVariant = Color(0xFF24212F),
            onSurface = Color(0xFFF3F0FA),
            onSurfaceVariant = Color(0xFFB8B2C6),
            outline = Color(0xFF3B3748),
            error = Color(0xFFFFB4AB)
        )
    } else {
        lightColorScheme(
            primary = primary,
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = primary.copy(alpha = 0.22f),
            onPrimaryContainer = Color(0xFF211832),
            secondary = primary.copy(alpha = 0.82f),
            background = Color(0xFFF7F5FA),
            surface = Color(0xFFFFFBFF),
            surfaceVariant = Color(0xFFEDE9F2),
            onSurface = Color(0xFF201C27),
            onSurfaceVariant = Color(0xFF625C6B),
            outline = Color(0xFFD4CFDA),
            error = Color(0xFFBA1A1A)
        )
    }
    MaterialTheme(colorScheme = colors, typography = Typography(), content = content)
}

private enum class MainTab(val title: String, val icon: ImageVector) {
    Chats("Чаты", Icons.Outlined.ChatBubbleOutline),
    Contacts("Контакты", Icons.Outlined.PeopleAlt),
    Search("Поиск", Icons.Outlined.Search),
    Profile("Профиль", Icons.Outlined.PersonOutline),
    Settings("Настройки", Icons.Outlined.Settings);

    companion object {
        val navigationItems = listOf(Chats, Contacts, Settings)
    }
}

private data class ProfileEditDraft(
    val firstName: String,
    val lastName: String,
    val bio: String,
    val profileColor: String,
    val emojiStatus: String,
    val customStatus: String,
    val customStatusExpiresAt: Long?,
    val personalChannelId: String,
    val profileFrame: String
)

@Composable
private fun QuartaRoot() {
    val context = LocalContext.current
    val repository = remember { AccountRepository(context) }
    val scope = rememberCoroutineScope()
    val themePrefs = remember {
        context.getSharedPreferences("quarta_appearance", android.content.Context.MODE_PRIVATE)
    }
    var themeMode by remember { mutableStateOf(QuartaThemeState.mode) }
    var paletteId by remember { mutableStateOf(QuartaThemeState.palette) }

    LaunchedEffect(Unit) {
        themeMode = themePrefs.getString("theme_mode", "dark") ?: "dark"
        paletteId = themePrefs.getString("palette_id", "violet") ?: "violet"
        QuartaThemeState.mode = themeMode
        QuartaThemeState.palette = paletteId
    }

    fun changeThemeMode(value: String) {
        themeMode = value
        QuartaThemeState.mode = value
        themePrefs.edit().putString("theme_mode", value).apply()
    }

    fun changePalette(value: String) {
        paletteId = value
        QuartaThemeState.palette = value
        themePrefs.edit().putString("palette_id", value).apply()
    }
    var profile by remember { mutableStateOf<QuartaProfile?>(null) }
    var savedAccounts by remember { mutableStateOf(repository.savedAccounts()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var tab by rememberSaveable { mutableStateOf(MainTab.Chats) }
    var addAccountDialog by remember { mutableStateOf(false) }

    BackHandler(enabled = tab == MainTab.Profile || tab == MainTab.Search) {
        tab = if (tab == MainTab.Profile) MainTab.Settings else MainTab.Chats
    }

    LaunchedEffect(Unit) {
        for (username in savedAccounts) {
            val result = runCatching { repository.switchTo(username) }
            if (result.isSuccess) {
                profile = result.getOrThrow()
                break
            }
        }
    }

    fun launchAccountTask(task: suspend () -> QuartaProfile) {
        scope.launch {
            loading = true
            error = null
            runCatching { task() }
                .onSuccess {
                    profile = it
                    savedAccounts = repository.savedAccounts()
                    tab = MainTab.Chats
                }
                .onFailure { error = it.message ?: "Не удалось выполнить действие" }
            loading = false
        }
    }

    if (profile == null) {
        AuthScreen(
            loading = loading,
            error = error,
            onLogin = { username, password -> launchAccountTask { repository.signIn(username, password) } },
            onRegister = { username, password, first, last ->
                launchAccountTask { repository.createAccount(username, password, first, last) }
            }
        )
        return
    }

    val activeProfile = profile!!
    LaunchedEffect(activeProfile.uid) {
        while (true) {
            runCatching { repository.touchCurrentSession(activeProfile) }
            delay(60_000L)
        }
    }
    DisposableEffect(activeProfile.uid, activeProfile.nickname) {
        val listener = repository.observeCurrentSessionRevocation(
            profile = activeProfile,
            onRevoked = {
                scope.launch {
                    repository.signOut(activeProfile.nickname, removeSessionRecord = false)
                    savedAccounts = repository.savedAccounts()
                    profile = null
                    Toast.makeText(context, "Эта сессия завершена на другом устройстве", Toast.LENGTH_LONG).show()
                }
            },
            onError = { error = it.message ?: "Не удалось проверить статус сессии" }
        )
        onDispose { listener.remove() }
    }
    val chatRepository = remember(activeProfile.uid) {
        ChatRepository(repository.databaseFor(activeProfile), repository)
    }
    var pendingChat by remember { mutableStateOf<ChatItem?>(null) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface, tonalElevation = 0.dp) {
                MainTab.navigationItems.forEach { item ->
                    val selected = tab == item
                    val iconScale by animateFloatAsState(
                        targetValue = if (selected) 1.12f else 1f,
                        animationSpec = spring(dampingRatio = 0.68f, stiffness = 520f),
                        label = "nav-icon"
                    )
                    NavigationBarItem(
                        selected = selected,
                        onClick = { tab = item },
                        icon = {
                            Icon(item.icon, item.title, modifier = Modifier.size(23.dp).scale(iconScale))
                        },
                        label = { Text(item.title, fontSize = 12.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = Color(0xFF352D4B),
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    )
                }
            }
        }
    ) { insets ->
        AnimatedContent(
            targetState = tab,
            modifier = Modifier.fillMaxSize().padding(insets),
            transitionSpec = {
                (fadeIn(spring(stiffness = 520f)) +
                    slideInHorizontally(initialOffsetX = { it / 16 }, animationSpec = spring(dampingRatio = 0.88f, stiffness = 520f))) togetherWith
                    (fadeOut(spring(stiffness = 620f)) +
                        slideOutHorizontally(targetOffsetX = { -it / 22 }, animationSpec = spring(dampingRatio = 0.92f, stiffness = 620f)))
            },
            label = "quarta-pages"
        ) { page ->
            when (page) {
                MainTab.Chats -> ChatsScreen(
                    profile = activeProfile,
                    repository = chatRepository,
                    pendingChat = pendingChat,
                    onPendingConsumed = { pendingChat = null },
                    onFindPeople = { tab = MainTab.Search }
                )
                MainTab.Contacts -> ContactsScreen(
                    profile = activeProfile,
                    repository = chatRepository,
                    onOpenChat = { chat ->
                        pendingChat = chat
                        tab = MainTab.Chats
                    }
                )
                MainTab.Search -> SearchScreen(
                    profile = activeProfile,
                    repository = chatRepository,
                    onOpenChat = { chat ->
                        pendingChat = chat
                        tab = MainTab.Chats
                    }
                )
                MainTab.Profile -> ProfileScreen(
                    profile = activeProfile,
                    repository = chatRepository,
                    onUploadImage = { uri, target ->
                        scope.launch {
                            runCatching {
                                if (target == "video_avatar") repository.uploadProfileVideoAvatar(activeProfile, uri)
                                else repository.uploadProfileImage(activeProfile, uri, target)
                            }
                                .onSuccess {
                                    profile = it
                                    val message = when (target) {
                                        "avatar" -> "Фото профиля обновлено"
                                        "video_avatar" -> "Видеоаватар обновлён"
                                        else -> "Обложка профиля обновлена"
                                    }
                                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                                }
                                .onFailure {
                                    Toast.makeText(context, it.message ?: "Не удалось загрузить изображение", Toast.LENGTH_LONG).show()
                                }
                        }
                    },
                    onSave = { draft ->
                        scope.launch {
                            runCatching {
                                repository.updateProfile(
                                    activeProfile,
                                    draft.firstName,
                                    draft.lastName,
                                    draft.bio,
                                    draft.profileColor,
                                    draft.emojiStatus,
                                    draft.customStatus,
                                    draft.customStatusExpiresAt,
                                    draft.personalChannelId,
                                    draft.profileFrame
                                )
                            }
                                .onSuccess {
                                    profile = it
                                    Toast.makeText(context, "Профиль сохранён", Toast.LENGTH_SHORT).show()
                                }
                                .onFailure {
                                    Toast.makeText(context, it.message ?: "Ошибка сохранения", Toast.LENGTH_LONG).show()
                                }
                        }
                    }
                )
                MainTab.Settings -> SettingsScreen(
                    profile = profile!!,
                    accounts = savedAccounts,
                    accountRepository = repository,
                    onProfileUpdated = { profile = it },
                    onOpenProfile = { tab = MainTab.Profile },
                    themeMode = themeMode,
                    paletteId = paletteId,
                    onThemeModeChange = ::changeThemeMode,
                    onPaletteChange = ::changePalette,
                    onAddAccount = { addAccountDialog = true },
                    onSwitchAccount = { name -> launchAccountTask { repository.switchTo(name) } },
                    onSignOut = {
                        scope.launch {
                            repository.signOut(profile!!.nickname)
                            savedAccounts = repository.savedAccounts()
                            profile = null
                        }
                    },
                    onSignOutAll = {
                        scope.launch {
                            repository.signOutAll()
                            savedAccounts = emptyList()
                            profile = null
                        }
                    }
                )
            }
        }
    }

    if (addAccountDialog) {
        AddAccountDialog(
            onDismiss = { addAccountDialog = false },
            onAdd = { username, password ->
                if (savedAccounts.size >= 5 && savedAccounts.none { it.equals(username.removePrefix("@"), true) }) {
                    Toast.makeText(context, "Можно добавить не более пяти аккаунтов", Toast.LENGTH_SHORT).show()
                } else {
                    addAccountDialog = false
                    launchAccountTask { repository.signIn(username, password) }
                }
            }
        )
    }
}

@Composable
private fun AuthScreen(
    loading: Boolean,
    error: String?,
    onLogin: (String, String) -> Unit,
    onRegister: (String, String, String, String) -> Unit
) {
    var register by rememberSaveable { mutableStateOf(false) }
    var nickname by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var firstName by rememberSaveable { mutableStateOf("") }
    var lastName by rememberSaveable { mutableStateOf("") }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(24.dp), contentAlignment = Alignment.Center) {
        Column(verticalArrangement = Arrangement.spacedBy(15.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.size(72.dp).clip(RoundedCornerShape(24.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF7664D8), Color(0xFF342B58)))),
                contentAlignment = Alignment.Center
            ) { Text("Q", color = Color.White, fontSize = 35.sp, fontWeight = FontWeight.Black) }
            Text("quarta", fontSize = 31.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            Text(if (register) "Создание аккаунта" else "Рады снова видеть", color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (register) {
                QInput(firstName, { firstName = it }, "Имя")
                QInput(lastName, { lastName = it }, "Фамилия")
            }
            QInput(nickname, { nickname = it }, "@username")
            OutlinedTextField(
                value = password, onValueChange = { password = it },
                modifier = Modifier.fillMaxWidth(), label = { Text("Пароль") },
                visualTransformation = PasswordVisualTransformation(),
                shape = RoundedCornerShape(18.dp), singleLine = true
            )
            if (error != null) Text(error, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
            Button(
                onClick = {
                    if (register) onRegister(nickname, password, firstName, lastName)
                    else onLogin(nickname, password)
                },
                enabled = !loading,
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(18.dp)
            ) { Text(if (loading) "Подключаемся…" else if (register) "Создать аккаунт" else "Войти") }
            TextButton(onClick = { register = !register }) {
                Text(if (register) "Уже есть аккаунт? Войти" else "Создать новый аккаунт")
            }
            Text("До 5 аккаунтов на одном устройстве", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
        }
    }
}

@Composable
private fun QInput(value: String, onChange: (String) -> Unit, label: String) {
    OutlinedTextField(
        value = value, onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(), label = { Text(label) },
        singleLine = true, shape = RoundedCornerShape(18.dp)
    )
}

@Composable
private fun ContactsScreen(
    profile: QuartaProfile,
    repository: ChatRepository,
    onOpenChat: (ChatItem) -> Unit
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var contacts by remember { mutableStateOf(emptyList<UserSearchResult>()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    fun refresh() {
        scope.launch {
            loading = true
            runCatching { repository.loadContacts(profile) }
                .onSuccess { contacts = it }
                .onFailure { error = it.message ?: "Не удалось загрузить контакты" }
            loading = false
        }
    }

    LaunchedEffect(profile.uid) { refresh() }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Контакты", color = MaterialTheme.colorScheme.onSurface, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Text("${contacts.size} сохранённых", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
            }
            IconButton(onClick = { refresh() }) {
                Icon(Icons.Outlined.Refresh, "Обновить", tint = MaterialTheme.colorScheme.primary)
            }
        }
        Spacer(Modifier.height(12.dp))
        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            error != null -> Text(error!!, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
            contacts.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                EmptyState(Icons.Outlined.PeopleAlt, "Контактов пока нет", "Найди человека во вкладке «Поиск» и добавь его в контакты.")
            }
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                items(contacts, key = { it.uid }) { contact ->
                    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(44.dp).clip(CircleShape).background(Color(0xFF39324F)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(contact.firstName.firstOrNull()?.uppercase() ?: "Q", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.width(11.dp))
                            Column(Modifier.weight(1f)) {
                                Text(contact.displayName, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                Text("@${contact.nickname}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                                if (contact.bio.isNotBlank()) Text(contact.bio, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, maxLines = 1)
                            }
                            FilledTonalIconButton(
                                onClick = {
                                    scope.launch {
                                        runCatching { repository.openDirectChat(profile, contact.uid) }
                                            .onSuccess(onOpenChat)
                                            .onFailure {
                                                Toast.makeText(context, it.message ?: "Не удалось открыть чат", Toast.LENGTH_LONG).show()
                                            }
                                    }
                                }
                            ) { Icon(Icons.Outlined.Chat, "Написать") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatsScreen(
    profile: QuartaProfile,
    repository: ChatRepository,
    pendingChat: ChatItem?,
    onPendingConsumed: () -> Unit,
    onFindPeople: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var chats by remember { mutableStateOf(emptyList<ChatItem>()) }
    var titles by remember { mutableStateOf(emptyMap<String, String>()) }
    var selectedChat by remember { mutableStateOf<ChatItem?>(null) }
    var showCreateRoom by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(profile.uid) {
        runCatching { repository.ensureFavorites(profile) }
            .onFailure { error = it.message ?: "Не удалось создать Избранное" }
    }

    DisposableEffect(profile.uid) {
        val listener = repository.observeChats(
            uid = profile.uid,
            onChanged = { chats = it },
            onError = { error = it.message ?: "Не удалось загрузить чаты" }
        )
        onDispose { listener.remove() }
    }

    LaunchedEffect(pendingChat?.id) {
        pendingChat?.let {
            selectedChat = it
            onPendingConsumed()
        }
    }

    LaunchedEffect(chats, profile.uid) {
        val updatedTitles = mutableMapOf<String, String>()
        for (chat in chats) {
            updatedTitles[chat.id] = runCatching { repository.resolveTitle(profile, chat) }
                .getOrDefault(if (chat.type == "favorites") "Избранное" else "Беседа")
        }
        titles = updatedTitles
    }

    AnimatedContent(
        targetState = selectedChat,
        transitionSpec = {
            (fadeIn(spring(stiffness = 520f)) +
                slideInHorizontally(initialOffsetX = { it / 12 }, animationSpec = spring(dampingRatio = 0.88f, stiffness = 460f))) togetherWith
                (fadeOut(spring(stiffness = 600f)) +
                    slideOutHorizontally(targetOffsetX = { -it / 16 }, animationSpec = spring(dampingRatio = 0.92f, stiffness = 560f)))
        },
        label = "chat-navigation"
    ) { chat ->
        if (chat == null) {
            Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(horizontal = 20.dp)) {
                Spacer(Modifier.height(18.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Quarta", color = MaterialTheme.colorScheme.onSurface, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                        Text("Привет, ${profile.firstName}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                    }
                    IconButton(onClick = onFindPeople) {
                        Icon(Icons.Outlined.EditNote, "Найти собеседника", tint = MaterialTheme.colorScheme.primary)
                    }
                    IconButton(onClick = { showCreateRoom = true }) {
                        Icon(Icons.Outlined.Add, "Создать группу или канал", tint = MaterialTheme.colorScheme.primary)
                    }
                }
                Spacer(Modifier.height(12.dp))
                if (error != null) {
                    Text(error!!, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                    Spacer(Modifier.height(8.dp))
                }
                if (chats.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        EmptyState(
                            Icons.Outlined.Forum,
                            "Пока тихо",
                            "Здесь будут личные беседы и Избранное. Найди человека через поиск, чтобы начать общение."
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(9.dp),
                        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)
                    ) {
                        items(chats, key = { it.id }) { item ->
                            ChatListCard(
                                chat = item,
                                title = titles[item.id] ?: if (item.type == "favorites") "Избранное" else "Беседа",
                                onClick = { selectedChat = item }
                            )
                        }
                    }
                }
            }
        } else {
            ChatRoomScreen(
                profile = profile,
                chat = chat,
                title = titles[chat.id] ?: if (chat.type == "favorites") "Избранное" else chat.title.ifBlank { "Беседа" },
                repository = repository,
                onBack = { selectedChat = null }
            )
        }
    }

    if (showCreateRoom) {
        NewRoomDialog(
            profile = profile,
            repository = repository,
            onDismiss = { showCreateRoom = false },
            onCreated = { created ->
                selectedChat = created
                showCreateRoom = false
            }
        )
    }
}

@Composable
private fun NewRoomDialog(
    profile: QuartaProfile,
    repository: ChatRepository,
    onDismiss: () -> Unit,
    onCreated: (ChatItem) -> Unit
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var roomType by remember { mutableStateOf("group") }
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var channelUsername by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf(emptyList<UserSearchResult>()) }
    var selectedMembers by remember { mutableStateOf(emptyMap<String, UserSearchResult>()) }
    var creating by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(query, roomType) {
        if (roomType != "group" || query.trim().length < 2) {
            results = emptyList()
        } else {
            delay(300)
            runCatching { repository.searchUsers(query, profile.uid) }
                .onSuccess { results = it }
                .onFailure { error = it.message ?: "Поиск участников не удался" }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (roomType == "group") "Новая группа" else "Новый канал") },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = roomType == "group",
                        onClick = { roomType = "group"; error = null },
                        label = { Text("Группа") },
                        leadingIcon = { Icon(Icons.Outlined.Groups, null) }
                    )
                    FilterChip(
                        selected = roomType == "channel",
                        onClick = { roomType = "channel"; error = null },
                        label = { Text("Канал") },
                        leadingIcon = { Icon(Icons.Outlined.Campaign, null) }
                    )
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Название") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp)
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Описание (необязательно)") },
                    maxLines = 3,
                    shape = RoundedCornerShape(16.dp)
                )
                if (roomType == "channel") {
                    OutlinedTextField(
                        value = channelUsername,
                        onValueChange = { channelUsername = it.removePrefix("@").filter { ch -> ch.isLetterOrDigit() || ch == '_' }.take(15) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("@username канала") },
                        prefix = { Text("@", color = MaterialTheme.colorScheme.primary) },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp)
                    )
                    Text(
                        "Публичный канал будет находиться через поиск. Публикации доступны посетителям канала; личные беседы и группы остаются зашифрованными.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 11.sp
                    )
                }
                if (roomType == "group") {
                    Text("Участники", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Найти по @username") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp)
                    )
                    if (selectedMembers.isNotEmpty()) {
                        Text("Выбрано: ${selectedMembers.size}", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
                        selectedMembers.values.forEach { member ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("@${member.nickname}", color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f), fontSize = 12.sp)
                                IconButton(onClick = {
                                    selectedMembers = selectedMembers - member.uid
                                }) { Icon(Icons.Outlined.Close, "Убрать", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                            }
                        }
                    }
                    Column(
                        Modifier.fillMaxWidth().heightIn(max = 180.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        results.forEach { user ->
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(user.displayName, color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp)
                                    Text("@${user.nickname}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                                }
                                Checkbox(
                                    checked = selectedMembers.containsKey(user.uid),
                                    onCheckedChange = { checked ->
                                        selectedMembers = if (checked) selectedMembers + (user.uid to user)
                                        else selectedMembers - user.uid
                                    }
                                )
                            }
                        }
                    }
                    Text("Участники получат отдельный зашифрованный ключ комнаты.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                } else {
                    Text("Вы будете владельцем и администратором. Публиковать смогут только администраторы.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                }
                if (error != null) {
                    Text(error!!, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (!creating) {
                        creating = true
                        scope.launch {
                            val result = runCatching {
                                if (roomType == "group") {
                                    repository.createGroup(profile, title, selectedMembers.keys.toList(), description)
                                } else {
                                    repository.createChannel(profile, title, channelUsername, description)
                                }
                            }
                            result.onSuccess(onCreated).onFailure {
                                error = it.message ?: "Не удалось создать комнату"
                                Toast.makeText(context, error, Toast.LENGTH_LONG).show()
                            }
                            creating = false
                        }
                    }
                },
                enabled = !creating && title.isNotBlank() && (if (roomType == "channel") channelUsername.matches(Regex("[A-Za-z0-9_]{3,15}")) else selectedMembers.isNotEmpty())
            ) {
                Text(if (creating) "Создаём…" else "Создать")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !creating) { Text("Отмена") } }
    )
}

@Composable
private fun ChatListCard(chat: ChatItem, title: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(Color(0xFF39324F)),
                contentAlignment = Alignment.Center
            ) {
                val icon = when (chat.type) {
                    "favorites" -> Icons.Outlined.Bookmark
                    "group" -> Icons.Outlined.Groups
                    "channel" -> Icons.Outlined.Campaign
                    else -> Icons.Outlined.PersonOutline
                }
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(23.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1)
                Text(
                    when (chat.type) {
                        "favorites" -> "Личные заметки и сохранённые сообщения"
                        "group" -> "${chat.participants.size} участника"
                        "channel" -> "Канал Quarta"
                        else -> "Личная переписка"
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    maxLines = 1
                )
            }
            Icon(Icons.Outlined.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatRoomScreen(
    profile: QuartaProfile,
    chat: ChatItem,
    title: String,
    repository: ChatRepository,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    var roomChat by remember(chat.id) { mutableStateOf(chat) }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    var messages by remember(roomChat.id) { mutableStateOf(emptyList<ChatMessage>()) }
    var decrypted by remember(roomChat.id) { mutableStateOf(emptyList<DecryptedMessage>()) }
    var draft by rememberSaveable(roomChat.id) { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var replyingTo by remember(roomChat.id) { mutableStateOf<ChatMessage?>(null) }
    var someoneTyping by remember(roomChat.id) { mutableStateOf(false) }
    var typingActive by remember(roomChat.id) { mutableStateOf(false) }
    var typingJob by remember(roomChat.id) { mutableStateOf<Job?>(null) }
    var selectedActionMessage by remember(roomChat.id) { mutableStateOf<DecryptedMessage?>(null) }
    var editingMessage by remember(roomChat.id) { mutableStateOf<DecryptedMessage?>(null) }
    var deletingMessage by remember(roomChat.id) { mutableStateOf<ChatMessage?>(null) }
    var editDraft by remember { mutableStateOf("") }
    var showRoomInfo by remember { mutableStateOf(false) }
    var showAttachmentPicker by remember { mutableStateOf(false) }
    var attachmentSending by remember { mutableStateOf(false) }
    var attachmentProgress by remember { mutableStateOf<String?>(null) }
    val mediaUploader = remember(context) { CloudinaryImageUploader(context) }
    var channelJoined by rememberSaveable(roomChat.id, profile.uid) {
        mutableStateOf(roomChat.type != "channel" || roomChat.ownerUid == profile.uid || profile.uid in roomChat.memberUids || profile.uid in roomChat.participants)
    }
    var channelSubscribeLoading by remember { mutableStateOf(false) }
    val isChannelPublisher = roomChat.type == "channel" &&
        (roomChat.ownerUid == profile.uid || profile.uid in roomChat.admins)
    val messageListState = rememberLazyListState()
    val wallpaperPrefs = remember {
        context.getSharedPreferences("quarta_chat_appearance", android.content.Context.MODE_PRIVATE)
    }
    var wallpaperId by rememberSaveable(roomChat.id, profile.uid) {
        mutableStateOf(wallpaperPrefs.getString("${profile.uid}_${roomChat.id}", "default") ?: "default")
    }
    val wallpaperBrush = when (wallpaperId) {
        "aurora" -> Brush.verticalGradient(listOf(Color(0xFF102C36), Color(0xFF20233E), Color(0xFF181724)))
        "sunset" -> Brush.verticalGradient(listOf(Color(0xFF4D2738), Color(0xFF5A3A43), Color(0xFF1D1A27)))
        "minimal" -> Brush.verticalGradient(listOf(MaterialTheme.colorScheme.surface, MaterialTheme.colorScheme.background))
        else -> Brush.verticalGradient(listOf(MaterialTheme.colorScheme.background, MaterialTheme.colorScheme.surface))
    }
    var error by remember { mutableStateOf<String?>(null) }

    fun handleDraftChange(value: String) {
        draft = value
        if (value.isBlank()) {
            typingJob?.cancel()
            typingActive = false
            scope.launch { runCatching { repository.setTyping(profile, roomChat, false) } }
            return
        }
        if (!typingActive) {
            typingActive = true
            scope.launch { runCatching { repository.setTyping(profile, roomChat, true) } }
        }
        typingJob?.cancel()
        typingJob = scope.launch {
            delay(2_500)
            runCatching { repository.setTyping(profile, roomChat, false) }
            typingActive = false
        }
    }

    fun sendCurrentDraft() {
        val text = draft.trim()
        if (text.isBlank() || sending) return
        val replyId = replyingTo?.id
        typingJob?.cancel()
        typingActive = false
        scope.launch { runCatching { repository.setTyping(profile, roomChat, false) } }
        draft = ""
        replyingTo = null
        focusManager.clearFocus()
        sending = true
        scope.launch {
            runCatching { repository.sendText(profile, roomChat, text, replyId) }
                .onFailure {
                    draft = text
                    Toast.makeText(context, it.message ?: "Не удалось отправить сообщение", Toast.LENGTH_LONG).show()
                }
            sending = false
        }
    }

    DisposableEffect(roomChat.id, profile.uid) {
        val listener = repository.observeTyping(
            chatId = roomChat.id,
            currentUid = profile.uid,
            onChanged = { someoneTyping = it },
            onError = { error = it.message ?: "Не удалось получить статус набора" }
        )
        onDispose {
            listener.remove()
            typingJob?.cancel()
            if (typingActive) {
                scope.launch { runCatching { repository.setTyping(profile, roomChat, false) } }
            }
        }
    }

    DisposableEffect(roomChat.id, profile.uid) {
        val listener = repository.observeChat(
            chatId = roomChat.id,
            onChanged = { updated ->
                roomChat = updated
                channelJoined = updated.type != "channel" ||
                    updated.ownerUid == profile.uid ||
                    profile.uid in updated.memberUids || profile.uid in updated.participants
            },
            onError = { error = it.message ?: "Не удалось обновить данные беседы" }
        )
        onDispose { listener.remove() }
    }

    DisposableEffect(roomChat.id, profile.uid) {
        val listener = repository.observeMessages(
            chatId = roomChat.id,
            onChanged = { messages = it },
            onError = { error = it.message ?: "Не удалось получить сообщения" }
        )
        onDispose { listener.remove() }
    }

    LaunchedEffect(messages, roomChat.id) {
        if (messages.isEmpty()) {
            decrypted = emptyList()
        } else {
            runCatching { repository.decryptMessages(profile, roomChat, messages) }
                .onSuccess { decrypted = it }
                .onFailure { error = it.message ?: "Ошибка расшифровки" }
            repository.markMessagesRead(profile, roomChat, messages)
        }
    }

    LaunchedEffect(decrypted.size, roomChat.id) {
        if (decrypted.isNotEmpty()) {
            messageListState.animateScrollToItem(decrypted.lastIndex)
        }
    }

    Column(Modifier.fillMaxSize().background(wallpaperBrush).imePadding()) {
        Row(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)).padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) { Icon(Icons.Outlined.ArrowBack, "Назад", tint = MaterialTheme.colorScheme.onSurface) }
            Column(Modifier.weight(1f)) {
                Text(title, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1)
                Text(
                    if (someoneTyping) "Печатает…" else when (roomChat.type) {
                        "favorites" -> "Только вы"
                        "group" -> "${roomChat.participants.size} участника · E2EE"
                        "channel" -> "@${roomChat.nickname} · ${roomChat.participants.size} подписч."
                        else -> "Сквозное шифрование"
                    },
                    color = if (someoneTyping) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.sp
                )
            }
            IconButton(onClick = { showRoomInfo = true }) { Icon(Icons.Outlined.MoreVert, "Информация о беседе", tint = MaterialTheme.colorScheme.onSurface) }
        }

        if (error != null) {
            Text(error!!, color = MaterialTheme.colorScheme.error, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
        }

        if (decrypted.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                EmptyState(Icons.Outlined.Chat, "Начните диалог", "Сообщения шифруются на устройстве до отправки.")
            }
        } else {
            LazyColumn(
                state = messageListState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(decrypted, key = { it.message.id }) { item ->
                    val own = roomChat.type != "channel" && item.message.senderUid == profile.uid
                    val quotedText = item.message.replyTo?.let { id ->
                        decrypted.firstOrNull { it.message.id == id }?.text
                    }
                    AnimatedVisibility(
                        visible = true,
                        enter = fadeIn(spring(stiffness = 520f)) +
                            slideInVertically(initialOffsetY = { it / 10 }, animationSpec = spring(dampingRatio = 0.86f, stiffness = 460f)) +
                            expandVertically(animationSpec = spring(dampingRatio = 0.86f, stiffness = 460f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = if (own) Arrangement.End else Arrangement.Start
                        ) {
                            Surface(
                                color = if (own) Color(0xFF40365E) else MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(
                                    topStart = 20.dp,
                                    topEnd = 20.dp,
                                    bottomStart = if (own) 20.dp else 6.dp,
                                    bottomEnd = if (own) 6.dp else 20.dp
                                ),
                                modifier = Modifier
                                    .widthIn(max = 310.dp)
                                    .combinedClickable(
                                        onClick = {},
                                        onLongClick = { selectedActionMessage = item }
                                    )
                            ) {
                                Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                                    if (item.message.replyTo != null) {
                                        Text(
                                            quotedText?.take(90) ?: "Ответ на сообщение",
                                            color = MaterialTheme.colorScheme.primary,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1
                                        )
                                        Spacer(Modifier.height(4.dp))
                                    }
                                    item.message.attachment?.let { attachment ->
                                        MediaAttachmentMessage(
                                            attachment = attachment,
                                            onOpen = {
                                                runCatching {
                                                    context.startActivity(
                                                        Intent(Intent.ACTION_VIEW).apply {
                                                            setDataAndType(
                                                                Uri.parse(attachment.url),
                                                                attachment.mimeType.ifBlank { "*/*" }
                                                            )
                                                        }
                                                    )
                                                }.onFailure {
                                                    Toast.makeText(context, "Не удалось открыть вложение", Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        )
                                        if (item.text.isNotBlank()) Spacer(Modifier.height(7.dp))
                                    }
                                    if (item.text.isNotBlank()) {
                                        Text(item.text, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp)
                                    }
                                    if (item.message.reactions.isNotEmpty()) {
                                        Spacer(Modifier.height(6.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            item.message.reactions.entries.groupBy { it.value }.forEach { (emoji, entries) ->
                                                val selected = entries.any { it.key == profile.uid }
                                                Surface(
                                                    onClick = {
                                                        scope.launch {
                                                            runCatching { repository.toggleReaction(profile, roomChat, item.message, emoji) }
                                                                .onFailure { Toast.makeText(context, it.message ?: "Не удалось поставить реакцию", Toast.LENGTH_SHORT).show() }
                                                        }
                                                    },
                                                    enabled = roomChat.type != "channel" || channelJoined,
                                                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface.copy(alpha = 0.5f),
                                                    shape = RoundedCornerShape(99.dp)
                                                ) {
                                                    Text(
                                                        "$emoji ${entries.size}",
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        fontSize = 10.sp,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.End,
                                        modifier = Modifier.align(Alignment.End)
                                    ) {
                                        if (item.message.editedAt != null) {
                                            Text("изменено  ", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 9.sp)
                                        }
                                        Text(
                                            SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(item.message.createdAt)),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontSize = 10.sp
                                        )
                                        if (own) {
                                            Spacer(Modifier.width(4.dp))
                                            val wasRead = item.message.readBy.any { it != profile.uid }
                                            Icon(
                                                if (wasRead) Icons.Outlined.DoneAll else Icons.Outlined.Done,
                                                null,
                                                tint = if (wasRead) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(13.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (roomChat.type == "channel" && !channelJoined) {
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                tonalElevation = 2.dp
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "Публичный канал",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "Подпишитесь, чтобы канал появился в ваших чатах и вы могли ставить реакции.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                    Button(
                        onClick = {
                            if (!channelSubscribeLoading) {
                                channelSubscribeLoading = true
                                scope.launch {
                                    runCatching { repository.subscribeToChannel(profile, roomChat) }
                                        .onSuccess {
                                            channelJoined = true
                                            Toast.makeText(context, "Вы подписались на @${roomChat.nickname}", Toast.LENGTH_SHORT).show()
                                        }
                                        .onFailure {
                                            Toast.makeText(context, it.message ?: "Не удалось подписаться", Toast.LENGTH_LONG).show()
                                        }
                                    channelSubscribeLoading = false
                                }
                            }
                        },
                        enabled = !channelSubscribeLoading,
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        Icon(Icons.Outlined.Campaign, null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (channelSubscribeLoading) "Подписываемся…" else "Подписаться")
                    }
                }
            }
        } else if (roomChat.type == "channel" && !isChannelPublisher) {
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                tonalElevation = 2.dp
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Outlined.NotificationsActive, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text("Вы подписаны · Публиковать могут администраторы", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    Spacer(Modifier.width(4.dp))
                    TextButton(
                        onClick = {
                            scope.launch {
                                runCatching { repository.unsubscribeFromChannel(profile, roomChat) }
                                    .onSuccess {
                                        channelJoined = false
                                        Toast.makeText(context, "Вы отписались от канала", Toast.LENGTH_SHORT).show()
                                        onBack()
                                    }
                                    .onFailure {
                                        Toast.makeText(context, it.message ?: "Не удалось отписаться", Toast.LENGTH_LONG).show()
                                    }
                            }
                        }
                    ) { Text("Выйти") }
                }
            }
        } else {
            Surface(color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f), tonalElevation = 2.dp) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)) {
                    replyingTo?.let { reply ->
                        val preview = decrypted.firstOrNull { it.message.id == reply.id }?.text.orEmpty().take(110)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Ответ на сообщение", color = MaterialTheme.colorScheme.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Text(preview, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, maxLines = 1)
                            }
                            IconButton(onClick = { replyingTo = null }) {
                                Icon(Icons.Outlined.Close, "Отменить ответ")
                            }
                        }
                    }
                    if (attachmentSending) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(9.dp))
                            Text(
                                attachmentProgress ?: "Загружаем вложение…",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilledTonalIconButton(
                            onClick = {
                                focusManager.clearFocus()
                                showAttachmentPicker = true
                            },
                            enabled = !attachmentSending,
                            modifier = Modifier.size(48.dp),
                            shape = RoundedCornerShape(17.dp)
                        ) {
                            Icon(Icons.Outlined.AttachFile, "Прикрепить файл")
                        }
                        OutlinedTextField(
                            value = draft,
                            onValueChange = { handleDraftChange(it) },
                            modifier = Modifier.weight(1f),
                            placeholder = { Text(if (roomChat.type == "channel") "Новая публикация…" else "Сообщение…") },
                            shape = RoundedCornerShape(22.dp),
                            maxLines = 5,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(onSend = { sendCurrentDraft() })
                        )
                        FilledIconButton(
                            onClick = { sendCurrentDraft() },
                            enabled = draft.isNotBlank() && !sending,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Outlined.Send, if (roomChat.type == "channel") "Опубликовать" else "Отправить")
                        }
                    }
                }
            }
        }
    }

    if (showAttachmentPicker) {
        MediaAttachmentPickerSheet(
            onDismiss = { showAttachmentPicker = false },
            onSelected = { selectedMedia ->
                showAttachmentPicker = false
                if (selectedMedia.isNotEmpty() && !attachmentSending) {
                    attachmentSending = true
                    scope.launch {
                        try {
                            selectedMedia.forEachIndexed { index, file ->
                                attachmentProgress = if (selectedMedia.size > 1) {
                                    "Загружаем ${index + 1} из ${selectedMedia.size}: ${file.displayName}"
                                } else {
                                    "Загружаем: ${file.displayName}"
                                }
                                runCatching {
                                    val uploaded = mediaUploader.uploadAttachment(
                                        uri = file.uri,
                                        type = file.type,
                                        fileName = file.displayName
                                    )
                                    repository.sendAttachment(
                                        profile = profile,
                                        chat = roomChat,
                                        attachment = ChatAttachment(
                                            type = file.type,
                                            url = uploaded.secureUrl,
                                            fileName = file.displayName,
                                            mimeType = uploaded.mimeType,
                                            sizeBytes = uploaded.bytes,
                                            durationMs = uploaded.durationMs,
                                            width = uploaded.width,
                                            height = uploaded.height
                                        )
                                    )
                                }.onFailure { failure ->
                                    Toast.makeText(
                                        context,
                                        "Не удалось отправить ${file.displayName}: ${failure.message ?: "ошибка загрузки"}",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            }
                        } finally {
                            attachmentSending = false
                            attachmentProgress = null
                        }
                    }
                }
            }
        )
    }

    selectedActionMessage?.let { selected ->
        AlertDialog(
            onDismissRequest = { selectedActionMessage = null },
            title = { Text(if (selected.message.senderUid == profile.uid) "Ваше сообщение" else if (roomChat.type == "channel") "Публикация канала" else "Сообщение") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(selected.text, color = MaterialTheme.colorScheme.onSurface, maxLines = 4)
                    Text("Реакция", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf("❤️", "💜", "🔥", "😂", "👍", "😮").forEach { emoji ->
                            FilterChip(
                                selected = selected.message.reactions[profile.uid] == emoji,
                                onClick = {
                                    scope.launch {
                                        runCatching { repository.toggleReaction(profile, roomChat, selected.message, emoji) }
                                            .onFailure { Toast.makeText(context, it.message ?: "Не удалось поставить реакцию", Toast.LENGTH_SHORT).show() }
                                    }
                                    selectedActionMessage = null
                                },
                                label = { Text(emoji, fontSize = 13.sp) }
                            )
                        }
                    }
                    Text("Действия", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                }
            },
            confirmButton = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = {
                        replyingTo = selected.message
                        selectedActionMessage = null
                    }) { Text("Ответить") }
                    if (selected.message.senderUid == profile.uid ||
                        (roomChat.type == "channel" && (roomChat.ownerUid == profile.uid || profile.uid in roomChat.admins))
                    ) {
                        TextButton(onClick = {
                            editDraft = selected.text
                            editingMessage = selected
                            selectedActionMessage = null
                        }) { Text("Изменить") }
                        TextButton(onClick = {
                            deletingMessage = selected.message
                            selectedActionMessage = null
                        }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                            Text("Удалить")
                        }
                    }
                }
            }
        )
    }

    editingMessage?.let { selected ->
        AlertDialog(
            onDismissRequest = { editingMessage = null },
            title = { Text("Изменить сообщение") },
            text = {
                OutlinedTextField(
                    value = editDraft,
                    onValueChange = { editDraft = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 5,
                    shape = RoundedCornerShape(16.dp)
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val updatedText = editDraft
                    editingMessage = null
                    scope.launch {
                        runCatching { repository.editMessage(profile, roomChat, selected.message, updatedText) }
                            .onFailure { Toast.makeText(context, it.message ?: "Не удалось изменить сообщение", Toast.LENGTH_LONG).show() }
                    }
                }) { Text("Сохранить") }
            },
            dismissButton = { TextButton(onClick = { editingMessage = null }) { Text("Отмена") } }
        )
    }

    deletingMessage?.let { selected ->
        AlertDialog(
            onDismissRequest = { deletingMessage = null },
            title = { Text("Удалить сообщение?") },
            text = { Text("Оно будет удалено у всех участников этой беседы.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        deletingMessage = null
                        scope.launch {
                            runCatching { repository.deleteMessage(profile, roomChat, selected) }
                                .onFailure { Toast.makeText(context, it.message ?: "Не удалось удалить сообщение", Toast.LENGTH_LONG).show() }
                        }
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text("Удалить") }
            },
            dismissButton = { TextButton(onClick = { deletingMessage = null }) { Text("Отмена") } }
        )
    }

    if (showRoomInfo) {
        RoomInfoDialog(
            profile = profile,
            chat = roomChat,
            title = title,
            repository = repository,
            wallpaperId = wallpaperId,
            onWallpaperChange = { selected ->
                wallpaperId = selected
                wallpaperPrefs.edit().putString("${profile.uid}_${roomChat.id}", selected).apply()
            },
            onChatUpdated = { updated -> roomChat = updated },
            onLeaveGroup = {
                showRoomInfo = false
                onBack()
            },
            onDismiss = { showRoomInfo = false }
        )
    }
}



private enum class MediaPickerTab(val title: String) {
    Gallery("Галерея"),
    Music("Музыка"),
    Files("Файл")
}

private data class PickerMedia(
    val uri: Uri,
    val displayName: String,
    val mimeType: String,
    val dateAdded: Long,
    val type: String,
    val sizeBytes: Long = 0L,
    val durationMs: Long = 0L
)

private fun hasGalleryReadPermission(context: Context): Boolean {
    fun granted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == android.content.pm.PackageManager.PERMISSION_GRANTED
    return when {
        Build.VERSION.SDK_INT >= 34 ->
            granted(Manifest.permission.READ_MEDIA_IMAGES) ||
                granted(Manifest.permission.READ_MEDIA_VIDEO) ||
                granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        Build.VERSION.SDK_INT >= 33 ->
            granted(Manifest.permission.READ_MEDIA_IMAGES) || granted(Manifest.permission.READ_MEDIA_VIDEO)
        else -> granted(Manifest.permission.READ_EXTERNAL_STORAGE)
    }
}

private fun hasAudioReadPermission(context: Context): Boolean =
    if (Build.VERSION.SDK_INT >= 33) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_AUDIO) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
    } else {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
    }

private suspend fun loadPickerMedia(context: Context, tab: MediaPickerTab): List<PickerMedia> =
    withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val result = mutableListOf<PickerMedia>()
        val sources = when (tab) {
            MediaPickerTab.Gallery -> listOf(
                Triple(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "photo", false),
                Triple(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, "video", true)
            )
            MediaPickerTab.Music -> listOf(Triple(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, "music", true))
            MediaPickerTab.Files -> emptyList()
        }
        sources.forEach { (collection, type, hasDuration) ->
            runCatching {
                val projection = if (hasDuration) {
                    arrayOf(
                        MediaStore.MediaColumns._ID,
                        MediaStore.MediaColumns.DISPLAY_NAME,
                        MediaStore.MediaColumns.MIME_TYPE,
                        MediaStore.MediaColumns.DATE_ADDED,
                        MediaStore.Audio.Media.DURATION
                    )
                } else {
                    arrayOf(
                        MediaStore.MediaColumns._ID,
                        MediaStore.MediaColumns.DISPLAY_NAME,
                        MediaStore.MediaColumns.MIME_TYPE,
                        MediaStore.MediaColumns.DATE_ADDED
                    )
                }
                resolver.query(
                    collection,
                    projection,
                    null,
                    null,
                    "\${MediaStore.MediaColumns.DATE_ADDED} DESC"
                )?.use { cursor ->
                    val idIndex = cursor.getColumnIndex(MediaStore.MediaColumns._ID)
                    val nameIndex = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                    val mimeIndex = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                    val dateIndex = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED)
                    val durationIndex = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
                    var count = 0
                    while (cursor.moveToNext() && count < 80) {
                        val id = if (idIndex >= 0) cursor.getLong(idIndex) else continue
                        val itemUri = ContentUris.withAppendedId(collection, id)
                        val name = if (nameIndex >= 0) cursor.getString(nameIndex).orEmpty() else "Без названия"
                        val mime = if (mimeIndex >= 0) cursor.getString(mimeIndex).orEmpty() else ""
                        val date = if (dateIndex >= 0) cursor.getLong(dateIndex) else 0L
                        val duration = if (durationIndex >= 0) cursor.getLong(durationIndex) else 0L
                        val size = resolver.openAssetFileDescriptor(itemUri, "r")?.use { it.length } ?: 0L
                        result += PickerMedia(itemUri, name, mime, date, type, size, duration)
                        count++
                    }
                }
            }
        }
        result.sortedByDescending { it.dateAdded }
    }

private fun displayNameForUri(context: Context, uri: Uri): String =
    runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Файл"

private fun sizeLabel(bytes: Long): String = when {
    bytes >= 1024L * 1024L * 1024L -> "%.1f ГБ".format(bytes / (1024.0 * 1024.0 * 1024.0))
    bytes >= 1024L * 1024L -> "%.1f МБ".format(bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> "%.0f КБ".format(bytes / 1024.0)
    else -> "$bytes Б"
}

private fun durationLabel(durationMs: Long): String {
    val seconds = (durationMs / 1000L).coerceAtLeast(0L)
    return "%d:%02d".format(seconds / 60L, seconds % 60L)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun MediaAttachmentPickerSheet(
    onDismiss: () -> Unit,
    onSelected: (List<PickerMedia>) -> Unit
) {
    val context = LocalContext.current
    var selectedTab by rememberSaveable { mutableStateOf(MediaPickerTab.Gallery) }
    var media by remember { mutableStateOf(emptyList<PickerMedia>()) }
    var selectedUris by remember { mutableStateOf(setOf<String>()) }
    var loading by remember { mutableStateOf(false) }
    var permissionVersion by remember { mutableIntStateOf(0) }
    val selectedItems = media.filter { it.uri.toString() in selectedUris }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissionVersion++ }

    val documentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let {
            val mime = context.contentResolver.getType(it) ?: "application/octet-stream"
            val size = context.contentResolver.openAssetFileDescriptor(it, "r")?.use { fd -> fd.length } ?: 0L
            onSelected(
                listOf(
                    PickerMedia(
                        uri = it,
                        displayName = displayNameForUri(context, it),
                        mimeType = mime,
                        dateAdded = System.currentTimeMillis() / 1000L,
                        type = "file",
                        sizeBytes = size
                    )
                )
            )
        }
    }

    fun requestCurrentPermission() {
        val permissions = when (selectedTab) {
            MediaPickerTab.Gallery -> when {
                Build.VERSION.SDK_INT >= 34 -> arrayOf(
                    Manifest.permission.READ_MEDIA_IMAGES,
                    Manifest.permission.READ_MEDIA_VIDEO,
                    Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
                )
                Build.VERSION.SDK_INT >= 33 -> arrayOf(
                    Manifest.permission.READ_MEDIA_IMAGES,
                    Manifest.permission.READ_MEDIA_VIDEO
                )
                else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
            MediaPickerTab.Music -> if (Build.VERSION.SDK_INT >= 33) {
                arrayOf(Manifest.permission.READ_MEDIA_AUDIO)
            } else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
            MediaPickerTab.Files -> emptyArray()
        }
        val missing = permissions.filter {
            ContextCompat.checkSelfPermission(context, it) != android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) permissionLauncher.launch(missing.toTypedArray())
        else permissionVersion++
    }

    LaunchedEffect(selectedTab, permissionVersion) {
        selectedUris = emptySet()
        if (selectedTab == MediaPickerTab.Files) {
            media = emptyList()
        } else {
            val permitted = if (selectedTab == MediaPickerTab.Gallery) {
                hasGalleryReadPermission(context)
            } else {
                hasAudioReadPermission(context)
            }
            if (permitted) {
                loading = true
                media = loadPickerMedia(context, selectedTab)
                loading = false
            } else media = emptyList()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                Modifier.padding(top = 10.dp, bottom = 7.dp)
                    .size(width = 38.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f))
            )
        }
    ) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.78f).navigationBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        when (selectedTab) {
                            MediaPickerTab.Gallery -> "Недавние"
                            MediaPickerTab.Music -> "Музыка"
                            MediaPickerTab.Files -> "Файлы"
                        },
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        when (selectedTab) {
                            MediaPickerTab.Gallery -> "Фото и видео с устройства"
                            MediaPickerTab.Music -> "Аудиозаписи на устройстве"
                            MediaPickerTab.Files -> "Документы и другие файлы"
                        },
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, "Закрыть") }
            }

            when (selectedTab) {
                MediaPickerTab.Gallery, MediaPickerTab.Music -> {
                    val permitted = if (selectedTab == MediaPickerTab.Gallery) {
                        hasGalleryReadPermission(context)
                    } else hasAudioReadPermission(context)
                    if (!permitted) {
                        Column(
                            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                if (selectedTab == MediaPickerTab.Gallery) Icons.Outlined.PhotoLibrary else Icons.Outlined.LibraryMusic,
                                null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(44.dp)
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                if (selectedTab == MediaPickerTab.Gallery) "Разреши доступ к фото и видео" else "Разреши доступ к музыке",
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                "Quarta покажет файлы, которые доступны приложению.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(14.dp))
                            Button(onClick = { requestCurrentPermission() }) { Text("Разрешить доступ") }
                        }
                    } else if (loading) {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    } else if (media.isEmpty()) {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text(
                                if (selectedTab == MediaPickerTab.Gallery) "Пока нет фото и видео" else "Музыкальные файлы не найдены",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 13.sp
                            )
                        }
                    } else if (selectedTab == MediaPickerTab.Gallery) {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            gridItems(media, key = { it.uri.toString() }) { item ->
                                val selected = item.uri.toString() in selectedUris
                                Box(
                                    Modifier.fillMaxWidth().aspectRatio(0.82f)
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                        .clickable {
                                            selectedUris = if (selected) selectedUris - item.uri.toString()
                                            else selectedUris + item.uri.toString()
                                        }
                                ) {
                                    if (item.type == "photo") {
                                        AsyncImage(
                                            model = item.uri,
                                            contentDescription = item.displayName,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Box(
                                            Modifier.fillMaxSize().background(Color(0xFF282633)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                Icons.Outlined.PlayCircleOutline,
                                                null,
                                                tint = Color.White,
                                                modifier = Modifier.size(44.dp)
                                            )
                                        }
                                        Text(
                                            durationLabel(item.durationMs),
                                            color = Color.White,
                                            fontSize = 10.sp,
                                            modifier = Modifier.align(Alignment.BottomStart).padding(6.dp)
                                                .clip(RoundedCornerShape(5.dp))
                                                .background(Color.Black.copy(alpha = 0.62f))
                                                .padding(horizontal = 5.dp, vertical = 3.dp)
                                        )
                                    }
                                    Box(
                                        Modifier.align(Alignment.TopEnd).padding(7.dp)
                                            .size(23.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (selected) MaterialTheme.colorScheme.primary
                                                else Color.Black.copy(alpha = 0.18f)
                                            )
                                            .border(1.5.dp, Color.White, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (selected) Icon(
                                            Icons.Outlined.Check,
                                            null,
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            items(media, key = { it.uri.toString() }) { item ->
                                val selected = item.uri.toString() in selectedUris
                                Row(
                                    Modifier.fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.48f)
                                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
                                        )
                                        .clickable {
                                            selectedUris = if (selected) selectedUris - item.uri.toString()
                                            else selectedUris + item.uri.toString()
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        Modifier.size(42.dp).clip(RoundedCornerShape(12.dp))
                                            .background(MaterialTheme.colorScheme.primaryContainer),
                                        contentAlignment = Alignment.Center
                                    ) { Icon(Icons.Outlined.MusicNote, null, tint = MaterialTheme.colorScheme.primary) }
                                    Spacer(Modifier.width(11.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            item.displayName,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            "\${durationLabel(item.durationMs)} · \${sizeLabel(item.sizeBytes)}",
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontSize = 11.sp
                                        )
                                    }
                                    Icon(
                                        if (selected) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                                        null,
                                        tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                MediaPickerTab.Files -> {
                    Column(
                        Modifier.weight(1f).fillMaxWidth().padding(horizontal = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            Icons.Outlined.FolderOpen,
                            null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(Modifier.height(12.dp))
                        Text("Выбери файл", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                        Text(
                            "Документы, архивы и другие типы файлов.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(16.dp))
                        Button(onClick = { documentLauncher.launch(arrayOf("*/*")) }) {
                            Icon(Icons.Outlined.FolderOpen, null)
                            Spacer(Modifier.width(8.dp))
                            Text("Открыть файлы")
                        }
                    }
                }
            }

            if (selectedItems.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "\${selectedItems.size} выбрано",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Button(onClick = { onSelected(selectedItems) }) {
                        Icon(Icons.Outlined.Send, null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Отправить")
                    }
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.98f),
                tonalElevation = 5.dp,
                shadowElevation = 8.dp,
                shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    listOf(
                        MediaPickerTab.Gallery to Icons.Outlined.PhotoLibrary,
                        MediaPickerTab.Music to Icons.Outlined.MusicNote,
                        MediaPickerTab.Files to Icons.Outlined.InsertDriveFile
                    ).forEach { (tab, icon) ->
                        val selected = selectedTab == tab
                        Surface(
                            onClick = { selectedTab = tab },
                            modifier = Modifier.weight(1f),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f) else Color.Transparent,
                            shape = RoundedCornerShape(18.dp)
                        ) {
                            Column(
                                Modifier.padding(vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    icon,
                                    null,
                                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(24.dp)
                                )
                                Text(
                                    tab.title,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    fontSize = 11.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaAttachmentMessage(
    attachment: ChatAttachment,
    onOpen: () -> Unit
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(14.dp)
    when (attachment.type) {
        "photo" -> AsyncImage(
            model = attachment.url,
            contentDescription = attachment.fileName,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxWidth()
                .aspectRatio(
                    if (attachment.width > 0 && attachment.height > 0) {
                        (attachment.width.toFloat() / attachment.height.toFloat()).coerceIn(0.72f, 1.65f)
                    } else 1.25f
                )
                .clip(shape)
                .clickable(onClick = onOpen)
        )
        "video" -> {
            Box(
                Modifier.fillMaxWidth().height(188.dp).clip(shape)
                    .background(Color(0xFF17151F))
            ) {
                AndroidView(
                    factory = { viewContext ->
                        VideoView(viewContext).apply {
                            setVideoURI(Uri.parse(attachment.url))
                            val controller = MediaController(viewContext)
                            controller.setAnchorView(this)
                            setMediaController(controller)
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
                Column(
                    Modifier.align(Alignment.BottomStart).padding(8.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.Black.copy(alpha = 0.58f))
                        .padding(horizontal = 8.dp, vertical = 5.dp)
                ) {
                    Text(attachment.fileName, color = Color.White, maxLines = 1, fontSize = 11.sp)
                    Text(
                        "\${if (attachment.durationMs > 0L) durationLabel(attachment.durationMs) else "Видео"} · \${sizeLabel(attachment.sizeBytes)}",
                        color = Color.White.copy(alpha = 0.78f),
                        fontSize = 10.sp
                    )
                }
            }
        }
        "music" -> {
            val mediaPlayer = remember(attachment.url) { MediaPlayer() }
            var prepared by remember(attachment.url) { mutableStateOf(false) }
            var playing by remember(attachment.url) { mutableStateOf(false) }
            DisposableEffect(mediaPlayer, attachment.url) {
                mediaPlayer.setOnPreparedListener {
                    prepared = true
                }
                mediaPlayer.setOnCompletionListener {
                    playing = false
                    runCatching { mediaPlayer.seekTo(0) }
                }
                mediaPlayer.setOnErrorListener { _, _, _ ->
                    playing = false
                    false
                }
                runCatching {
                    mediaPlayer.setDataSource(context, Uri.parse(attachment.url))
                    mediaPlayer.prepareAsync()
                }
                onDispose {
                    runCatching { mediaPlayer.release() }
                }
            }
            Row(
                Modifier.fillMaxWidth().clip(shape)
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.9f))
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        if (prepared) {
                            if (playing) {
                                mediaPlayer.pause()
                                playing = false
                            } else {
                                mediaPlayer.start()
                                playing = true
                            }
                        }
                    },
                    enabled = prepared
                ) {
                    if (!prepared) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    else Icon(
                        if (playing) Icons.Outlined.PauseCircleFilled else Icons.Outlined.PlayCircleFilled,
                        null,
                        modifier = Modifier.size(34.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(Modifier.width(7.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        attachment.fileName,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "\${if (attachment.durationMs > 0L) durationLabel(attachment.durationMs) else "Аудиофайл"} · \${sizeLabel(attachment.sizeBytes)}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 11.sp
                    )
                }
                Icon(Icons.Outlined.MusicNote, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        else -> {
            Surface(
                onClick = onOpen,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.9f),
                shape = shape
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(11.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(42.dp).clip(RoundedCornerShape(11.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.InsertDriveFile, null, tint = MaterialTheme.colorScheme.primary)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            attachment.fileName,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "\${attachment.mimeType.ifBlank { "Файл" }} · \${sizeLabel(attachment.sizeBytes)}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 10.sp,
                            maxLines = 1
                        )
                    }
                    Icon(Icons.Outlined.Download, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun RoomInfoDialog(
    profile: QuartaProfile,
    chat: ChatItem,
    title: String,
    repository: ChatRepository,
    wallpaperId: String,
    onWallpaperChange: (String) -> Unit,
    onChatUpdated: (ChatItem) -> Unit,
    onLeaveGroup: () -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var showAddMembers by remember { mutableStateOf(false) }
    var memberCount by remember(chat.id) { mutableStateOf(chat.participants.size) }
    var members by remember(chat.id) { mutableStateOf(emptyList<UserSearchResult>()) }
    var adminUids by remember(chat.id) { mutableStateOf(chat.admins) }
    var pendingRemoval by remember { mutableStateOf<UserSearchResult?>(null) }
    var confirmLeave by remember { mutableStateOf(false) }
    LaunchedEffect(chat.admins) { adminUids = chat.admins }
    LaunchedEffect(chat.id, memberCount) {
        runCatching { repository.loadRoomMembers(chat) }
            .onSuccess {
                members = it
                if (chat.type == "channel") memberCount = it.size
            }
    }
    val subtitle = when (chat.type) {
        "favorites" -> "Личное пространство"
        "direct" -> "Личная переписка"
        "group" -> "Группа Quarta"
        "channel" -> "Канал Quarta"
        else -> "Беседа"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = null,
        text = {
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Box(
                    Modifier.fillMaxWidth().height(104.dp).clip(RoundedCornerShape(22.dp))
                        .background(Brush.linearGradient(listOf(Color(0xFF587D9A), Color(0xFF5B4B96), Color(0xFF2D2843)))),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        when (chat.type) {
                            "favorites" -> Icons.Outlined.Bookmark
                            "group" -> Icons.Outlined.Groups
                            "channel" -> Icons.Outlined.Campaign
                            else -> Icons.Outlined.Person
                        },
                        null,
                        tint = Color.White,
                        modifier = Modifier.size(37.dp)
                    )
                }
                Text(title, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                if (chat.description.isNotBlank()) {
                    Text(chat.description, color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp)
                }
                if (chat.type == "group" || chat.type == "channel") {
                    ProfileField(if (chat.type == "channel") "Подписчики" else "Участники", memberCount.toString())
                    if (chat.type == "channel" && chat.nickname.isNotBlank()) {
                        ProfileField("Юзернейм канала", "@${chat.nickname}")
                        ProfileField("Тип публикаций", "Публичные · доступны посетителям")
                    }
                    ProfileField("Владелец", if (chat.ownerUid == profile.uid) "Вы" else chat.ownerUid.ifBlank { "Не указан" })
                    ProfileField("Администраторы", chat.admins.size.toString())
                    ProfileField(
                        "Безопасность",
                        if (chat.type == "channel") "Публичный контент (не E2EE)" else "Сквозное шифрование ECDH P-256 + AES-GCM"
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (chat.type == "channel") "Подписчики" else "Участники группы",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                    members.forEach { member ->
                        val memberIsOwner = member.uid == chat.ownerUid
                        val memberIsAdmin = member.uid in adminUids
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val avatarColor = runCatching { Color(AndroidColor.parseColor(member.profileColor)) }
                                .getOrDefault(MaterialTheme.colorScheme.primaryContainer)
                            Box(
                                Modifier.size(34.dp).clip(CircleShape).background(avatarColor),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    member.firstName.firstOrNull()?.uppercase() ?: "Q",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            }
                            Spacer(Modifier.width(9.dp))
                            Column(Modifier.weight(1f)) {
                                Text(member.displayName, color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Text("@${member.nickname}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp)
                            }
                            if (memberIsOwner || memberIsAdmin) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = RoundedCornerShape(99.dp)
                                ) {
                                    Text(
                                        if (memberIsOwner) "Владелец" else "Админ",
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        fontSize = 9.sp,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            if (chat.type == "group" && chat.ownerUid == profile.uid && !memberIsOwner) {
                                IconButton(
                                    onClick = {
                                        scope.launch {
                                            runCatching {
                                                repository.setGroupAdmin(profile, chat, member.uid, !memberIsAdmin)
                                            }.onSuccess { updated ->
                                                adminUids = updated.admins
                                                onChatUpdated(updated)
                                            }.onFailure {
                                                Toast.makeText(context, it.message ?: "Не удалось изменить роль", Toast.LENGTH_LONG).show()
                                            }
                                        }
                                    }
                                ) {
                                    Icon(
                                        Icons.Outlined.Security,
                                        if (memberIsAdmin) "Снять права администратора" else "Назначить администратором",
                                        tint = if (memberIsAdmin) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                                IconButton(onClick = { pendingRemoval = member }) {
                                    Icon(Icons.Outlined.PersonRemove, "Удалить участника", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(19.dp))
                                }
                            }
                        }
                    }
                } else if (chat.type == "direct") {
                    ProfileField("Шифрование", "ECDH P-256 + AES-256-GCM")
                } else {
                    ProfileField("Видимость", "Только ваш аккаунт")
                    ProfileField("Шифрование", "Личный ключ устройства")
                }
                Spacer(Modifier.height(5.dp))
                Text("Обои чата", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                val wallpaperOptions = listOf(
                    "default" to "MD3 Expressive",
                    "aurora" to "Aurora",
                    "sunset" to "Warm Sunset",
                    "minimal" to "Minimal Tonal"
                )
                wallpaperOptions.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        pair.forEach { (id, label) ->
                            FilterChip(
                                selected = wallpaperId == id,
                                onClick = { onWallpaperChange(id) },
                                label = { Text(label, fontSize = 10.sp) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (chat.type == "group" && chat.ownerUid == profile.uid) {
                    TextButton(onClick = { showAddMembers = true }) { Text("Добавить участника") }
                }
                if (chat.type == "group" && chat.ownerUid != profile.uid && profile.uid in chat.participants) {
                    TextButton(
                        onClick = { confirmLeave = true },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) { Text("Покинуть группу") }
                }
                TextButton(onClick = onDismiss) { Text("Готово") }
            }
        }
    )
    if (showAddMembers) {
        AddMembersDialog(
            profile = profile,
            chat = chat,
            repository = repository,
            onDismiss = { showAddMembers = false },
            onAdded = { updated ->
                memberCount = updated.participants.size
                adminUids = updated.admins
                onChatUpdated(updated)
            }
        )
    }
    pendingRemoval?.let { member ->
        AlertDialog(
            onDismissRequest = { pendingRemoval = null },
            title = { Text("Удалить участника?") },
            text = { Text("@${member.nickname} потеряет доступ к новым сообщениям. Ключ группы будет обновлён.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingRemoval = null
                        scope.launch {
                            runCatching { repository.removeGroupMember(profile, chat, member.uid) }
                                .onSuccess { updated ->
                                    memberCount = updated.participants.size
                                    adminUids = updated.admins
                                    onChatUpdated(updated)
                                    members = members.filterNot { it.uid == member.uid }
                                }
                                .onFailure {
                                    Toast.makeText(context, it.message ?: "Не удалось удалить участника", Toast.LENGTH_LONG).show()
                                }
                        }
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text("Удалить") }
            },
            dismissButton = { TextButton(onClick = { pendingRemoval = null }) { Text("Отмена") } }
        )
    }
    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text("Покинуть группу?") },
            text = { Text("Ваш доступ будет удалён. Ключ группы изменится, чтобы новые сообщения не могли читать ушедшие участники.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmLeave = false
                        scope.launch {
                            runCatching { repository.leaveGroup(profile, chat) }
                                .onSuccess { onLeaveGroup() }
                                .onFailure {
                                    Toast.makeText(context, it.message ?: "Не удалось покинуть группу", Toast.LENGTH_LONG).show()
                                }
                        }
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text("Покинуть") }
            },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text("Отмена") } }
        )
    }
}

@Composable
private fun AddMembersDialog(
    profile: QuartaProfile,
    chat: ChatItem,
    repository: ChatRepository,
    onDismiss: () -> Unit,
    onAdded: (ChatItem) -> Unit
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf(emptyList<UserSearchResult>()) }
    var selected by remember { mutableStateOf(emptyMap<String, UserSearchResult>()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var contactUids by remember { mutableStateOf(emptySet<String>()) }

    LaunchedEffect(profile.uid) {
        runCatching { repository.loadContacts(profile) }
            .onSuccess { contactUids = it.map(UserSearchResult::uid).toSet() }
    }

    LaunchedEffect(query) {
        if (query.trim().length < 2) results = emptyList()
        else {
            delay(300)
            runCatching { repository.searchUsers(query, profile.uid) }
                .onSuccess { found ->
                    results = found.filter { it.uid !in chat.participants }
                }
                .onFailure { error = it.message ?: "Поиск не удался" }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Добавить участников") },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 430.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Найти по @username") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp)
                )
                if (selected.isNotEmpty()) {
                    Text("Выбрано: ${selected.size}", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
                }
                results.forEach { user ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(user.displayName, color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp)
                            Text("@${user.nickname}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                        }
                        Checkbox(
                            checked = selected.containsKey(user.uid),
                            onCheckedChange = { checked ->
                                selected = if (checked) selected + (user.uid to user) else selected - user.uid
                            }
                        )
                    }
                }
                if (error != null) Text(error!!, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                Text("После добавления будет создана новая версия ключа. История до вступления останется недоступной новичкам.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
            }
        },
        confirmButton = {
            Button(
                enabled = selected.isNotEmpty() && !loading,
                onClick = {
                    loading = true
                    scope.launch {
                        runCatching { repository.addMembers(profile, chat, selected.keys.toList()) }
                            .onSuccess {
                                onAdded(it)
                                Toast.makeText(context, "Участники добавлены", Toast.LENGTH_SHORT).show()
                                onDismiss()
                            }
                            .onFailure {
                                error = it.message ?: "Не удалось добавить участников"
                                loading = false
                            }
                    }
                }
            ) { Text(if (loading) "Добавляем…" else "Добавить") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !loading) { Text("Отмена") } }
    )
}

@Composable
private fun SearchScreen(
    profile: QuartaProfile,
    repository: ChatRepository,
    onOpenChat: (ChatItem) -> Unit
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf(emptyList<UserSearchResult>()) }
    var channels by remember { mutableStateOf(emptyList<ChatItem>()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var contactUids by remember { mutableStateOf(emptySet<String>()) }

    LaunchedEffect(profile.uid) {
        runCatching { repository.loadContacts(profile) }
            .onSuccess { contactUids = it.map { contact -> contact.uid }.toSet() }
            .onFailure { error = it.message ?: "Не удалось загрузить контакты" }
    }

    LaunchedEffect(query) {
        val term = query.trim()
        if (term.length < 2) {
            results = emptyList()
            channels = emptyList()
            error = null
        } else {
            delay(300)
            loading = true
            runCatching {
                val users = repository.searchUsers(term, profile.uid)
                val publicChannels = repository.searchChannels(term)
                users to publicChannels
            }.onSuccess { (users, publicChannels) ->
                results = users
                channels = publicChannels
                error = null
            }.onFailure { error = it.message ?: "Не удалось выполнить поиск" }
            loading = false
        }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(18.dp))
        Text("Поиск", color = MaterialTheme.colorScheme.onSurface, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(14.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("@username или название канала") },
            leadingIcon = { Icon(Icons.Outlined.Search, null) },
            trailingIcon = {
                if (query.isNotBlank()) IconButton(onClick = { query = "" }) {
                    Icon(Icons.Outlined.Close, "Очистить")
                }
            },
            shape = RoundedCornerShape(18.dp),
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search)
        )
        Spacer(Modifier.height(12.dp))
        when {
            loading -> Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            error != null -> Text(error!!, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
            query.length < 2 -> EmptyState(
                Icons.Outlined.Explore,
                "Найдите людей и каналы",
                "Введите минимум две буквы имени пользователя или названия канала."
            )
            results.isEmpty() && channels.isEmpty() -> EmptyState(
                Icons.Outlined.PersonSearch,
                "Ничего не найдено",
                "Проверьте написание @username или попробуйте другое название."
            )
            else -> LazyColumn(
                verticalArrangement = Arrangement.spacedBy(9.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                if (channels.isNotEmpty()) {
                    item { SectionTitle("Публичные каналы") }
                    items(channels, key = { "channel_${it.id}" }) { channel ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                Modifier.padding(13.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    Modifier.size(44.dp).clip(CircleShape).background(Color(0xFF39324F)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Outlined.Campaign, null, tint = MaterialTheme.colorScheme.primary)
                                }
                                Spacer(Modifier.width(11.dp))
                                Column(Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(channel.title, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                        if (channel.isVerified) {
                                            Spacer(Modifier.width(4.dp))
                                            Icon(Icons.Outlined.Verified, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
                                        }
                                    }
                                    Text("@${channel.nickname} · ${channel.participants.size} подписч.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                                    if (channel.description.isNotBlank()) Text(channel.description, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, maxLines = 1)
                                }
                                FilledTonalIconButton(onClick = { onOpenChat(channel) }) {
                                    Icon(Icons.Outlined.OpenInNew, "Открыть канал")
                                }
                            }
                        }
                    }
                }
                if (results.isNotEmpty()) {
                    item { SectionTitle("Люди") }
                    items(results, key = { it.uid }) { user ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                Modifier.padding(13.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    Modifier.size(44.dp).clip(CircleShape).background(Color(0xFF39324F)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(user.firstName.firstOrNull()?.uppercase() ?: "Q", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                                }
                                Spacer(Modifier.width(11.dp))
                                Column(Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(user.displayName, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                        if (user.verified) {
                                            Spacer(Modifier.width(4.dp))
                                            Icon(Icons.Outlined.Verified, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
                                        }
                                    }
                                    Text("@${user.nickname}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                                    if (user.bio.isNotBlank()) Text(user.bio, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, maxLines = 1)
                                }
                                IconButton(
                                    onClick = {
                                        scope.launch {
                                            runCatching {
                                                if (user.uid in contactUids) repository.removeContact(profile, user.uid)
                                                else repository.addContact(profile, user.uid)
                                            }.onSuccess {
                                                contactUids = if (user.uid in contactUids) contactUids - user.uid else contactUids + user.uid
                                            }.onFailure {
                                                Toast.makeText(context, it.message ?: "Не удалось изменить контакты", Toast.LENGTH_LONG).show()
                                            }
                                        }
                                    }
                                ) {
                                    Icon(
                                        if (user.uid in contactUids) Icons.Outlined.PersonRemove else Icons.Outlined.PersonAdd,
                                        if (user.uid in contactUids) "Убрать из контактов" else "Добавить в контакты",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                                FilledTonalIconButton(
                                    onClick = {
                                        scope.launch {
                                            runCatching { repository.openDirectChat(profile, user.uid) }
                                                .onSuccess(onOpenChat)
                                                .onFailure {
                                                    Toast.makeText(context, it.message ?: "Не удалось открыть чат", Toast.LENGTH_LONG).show()
                                                }
                                        }
                                    }
                                ) { Icon(Icons.Outlined.Chat, "Написать") }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SimpleListScreen(title: String, description: String, icon: ImageVector) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(24.dp)) {
        Text(title, color = MaterialTheme.colorScheme.onSurface, fontSize = 27.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(18.dp))
        EmptyState(icon, title, description)
    }
}

@Composable
private fun SearchScreen() {
    var query by rememberSaveable { mutableStateOf("") }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(22.dp)) {
        Text("Поиск", color = MaterialTheme.colorScheme.onSurface, fontSize = 27.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Люди, каналы и группы") },
            leadingIcon = { Icon(Icons.Outlined.Search, null) },
            shape = RoundedCornerShape(18.dp), singleLine = true
        )
        Spacer(Modifier.height(24.dp))
        EmptyState(Icons.Outlined.Explore, "Найдите своих", "Поиск по @username, людям и публичным каналам.")
    }
}

@Composable
private fun VideoAvatar(url: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val playerView = remember(url) {
        VideoView(context).apply {
            tag = url
            setVideoURI(Uri.parse(url))
            setOnPreparedListener { player ->
                player.isLooping = true
                player.setVolume(0f, 0f)
                start()
            }
        }
    }
    DisposableEffect(playerView) {
        onDispose { playerView.stopPlayback() }
    }
    AndroidView(
        factory = { playerView },
        modifier = modifier,
        update = { view ->
            if (view.tag != url) {
                view.tag = url
                view.setVideoURI(Uri.parse(url))
            }
        }
    )
}

@Composable
private fun ProfileScreen(
    profile: QuartaProfile,
    repository: ChatRepository,
    onSave: (ProfileEditDraft) -> Unit,
    onUploadImage: (Uri, String) -> Unit
) {
    var editorOpen by remember { mutableStateOf(false) }
    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { onUploadImage(it, "avatar") }
    }
    val videoAvatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { onUploadImage(it, "video_avatar") }
    }
    val bannerPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { onUploadImage(it, "banner") }
    }
    var channels by remember(profile.uid) { mutableStateOf(emptyList<ChatItem>()) }
    var joinedChats by remember(profile.uid) { mutableStateOf(emptyList<ChatItem>()) }
    var contacts by remember(profile.uid) { mutableStateOf(emptyList<UserSearchResult>()) }
    val bannerColor = remember(profile.profileColor) {
        runCatching { Color(AndroidColor.parseColor(profile.profileColor)) }
            .getOrDefault(Color(0xFF527C99))
    }

    LaunchedEffect(profile.uid) {
        runCatching { repository.loadOwnedChannels(profile) }
            .onSuccess { channels = it }
        runCatching { repository.loadContacts(profile) }
            .onSuccess { contacts = it }
    }
    DisposableEffect(profile.uid) {
        val listener = repository.observeChats(
            profile.uid,
            onChanged = { joinedChats = it },
            onError = { }
        )
        onDispose { listener.remove() }
    }

    val groups = joinedChats.filter { it.type == "group" }
    val joinedChannels = joinedChats.filter { it.type == "channel" }
    val visibleChannels = (channels + joinedChannels).distinctBy { it.id }

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(16.dp))
            Box(
                Modifier.fillMaxWidth().height(148.dp).clip(RoundedCornerShape(30.dp))
            ) {
                if (profile.bannerUrl.isNotBlank()) {
                    AsyncImage(
                        model = profile.bannerUrl,
                        contentDescription = "Обложка профиля",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.linearGradient(listOf(bannerColor, bannerColor.copy(alpha = 0.82f), Color(0xFF2D2843)))
                        )
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth().offset(y = (-42).dp).padding(horizontal = 18.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    Modifier.size(86.dp).clip(CircleShape).background(bannerColor)
                        .border(
                            width = if (profile.profileFrame == "none") 0.dp else 4.dp,
                            color = when (profile.profileFrame) {
                                "violet" -> Color(0xFFB9ACFF)
                                "neon" -> Color(0xFF70F0D0)
                                "gold" -> Color(0xFFFFD36A)
                                else -> Color.Transparent
                            },
                            shape = CircleShape
                        )
                        .padding(4.dp).clip(CircleShape).background(Color(0xFF29263A)),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        profile.videoAvatarUrl.isNotBlank() -> VideoAvatar(profile.videoAvatarUrl, Modifier.fillMaxSize().clip(CircleShape))
                        profile.avatarUrl.isNotBlank() -> AsyncImage(
                            model = profile.avatarUrl,
                            contentDescription = "Фото профиля",
                            modifier = Modifier.fillMaxSize().clip(CircleShape),
                            contentScale = ContentScale.Crop
                        )
                        else -> Text(profile.displayName.take(1).uppercase(), color = MaterialTheme.colorScheme.onSurface, fontSize = 29.sp, fontWeight = FontWeight.Bold)
                    }
                }
                if (profile.isOwner) BadgePill("QUARTA OWNER")
                else if (profile.subscription != "free") BadgePill(profile.subscription.uppercase())
            }
            Card(
                modifier = Modifier.fillMaxWidth().offset(y = (-26).dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(26.dp)
            ) {
                Column(Modifier.fillMaxWidth().padding(20.dp)) {
                    Row(verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(profile.displayName, color = MaterialTheme.colorScheme.onSurface, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                                if (profile.emojiStatus.isNotBlank()) {
                                    Spacer(Modifier.width(6.dp))
                                    Text(profile.emojiStatus, fontSize = 18.sp)
                                }
                            }
                            Spacer(Modifier.height(5.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFF5AD48A)))
                                Spacer(Modifier.width(7.dp))
                                Text("Профиль Quarta", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                            }
                        }
                        IconButton(onClick = { editorOpen = true }) {
                            Icon(Icons.Outlined.Edit, "Редактировать профиль", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    ProfileField("Имя пользователя", "@${profile.nickname}")
                    val aliases = profile.usernames.filterNot { it.equals(profile.nickname, true) }
                    if (aliases.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        ProfileField("Другие имена", aliases.joinToString(" · ") { "@$it" })
                    }
                    Spacer(Modifier.height(12.dp))
                    ProfileField("Биография", profile.bio.ifBlank { "Описание не указано" })
                    if (profile.customStatus.isNotBlank() &&
                        (profile.customStatusExpiresAt == null || profile.customStatusExpiresAt > System.currentTimeMillis())
                    ) {
                        Spacer(Modifier.height(12.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                "“${profile.customStatus}”",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 13.sp,
                                fontStyle = FontStyle.Italic,
                                modifier = Modifier.padding(horizontal = 15.dp, vertical = 13.dp)
                            )
                        }
                    }
                    if (profile.personalChannelId.isNotBlank()) {
                        val channel = visibleChannels.firstOrNull { it.id == profile.personalChannelId }
                        Spacer(Modifier.height(12.dp))
                        ProfileField("Личный канал", channel?.title ?: profile.personalChannelId)
                    }
                    Spacer(Modifier.height(14.dp))
                    SectionTitle("Сообщества и контакты")
                    ProfileField(
                        "Группы",
                        groups.take(4).joinToString(" · ") { it.title }.ifBlank { "Пока нет групп" }
                    )
                    Spacer(Modifier.height(8.dp))
                    ProfileField(
                        "Каналы",
                        visibleChannels.take(4).joinToString(" · ") { it.title }.ifBlank { "Пока нет каналов" }
                    )
                    Spacer(Modifier.height(8.dp))
                    ProfileField(
                        "Контакты",
                        contacts.take(5).joinToString(" · ") { it.firstName.ifBlank { it.nickname } }
                            .ifBlank { "Пока нет контактов" }
                    )
                }
            }
        }
    }
    if (editorOpen) {
        ProfileEditorDialog(
            profile = profile,
            channels = visibleChannels,
            onPickAvatar = { avatarPicker.launch("image/*") },
            onPickVideoAvatar = { videoAvatarPicker.launch("video/*") },
            onPickBanner = { bannerPicker.launch("image/*") },
            onDismiss = { editorOpen = false },
            onSave = { draft ->
                onSave(draft)
                editorOpen = false
            }
        )
    }
}

@Composable
private fun BadgePill(label: String) {
    Surface(color = Color(0xFF5A4A9F), shape = RoundedCornerShape(99.dp)) {
        Text(label, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp))
    }
}

@Composable
private fun ProfileField(label: String, value: String) {
    Surface(color = Color(0xFF302C3C), shape = RoundedCornerShape(17.dp)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 12.dp)) {
            Text(label.uppercase(), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
            Spacer(Modifier.height(4.dp))
            Text(value, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun ProfileEditorDialog(
    profile: QuartaProfile,
    channels: List<ChatItem>,
    onPickAvatar: () -> Unit,
    onPickVideoAvatar: () -> Unit,
    onPickBanner: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (ProfileEditDraft) -> Unit
) {
    var first by remember { mutableStateOf(profile.firstName) }
    var last by remember { mutableStateOf(profile.lastName) }
    var bio by remember { mutableStateOf(profile.bio) }
    var profileColor by remember { mutableStateOf(profile.profileColor) }
    var emojiStatus by remember { mutableStateOf(profile.emojiStatus) }
    var customStatus by remember { mutableStateOf(profile.customStatus) }
    var statusHours by remember { mutableIntStateOf(24) }
    var personalChannelId by remember { mutableStateOf(profile.personalChannelId) }
    var profileFrame by remember { mutableStateOf(profile.profileFrame) }
    var channelMenuExpanded by remember { mutableStateOf(false) }
    val hasSuper = profile.isOwner || profile.subscription != "free"
    val colorOptions = listOf(
        "#487898", "#5B43D6", "#0D9488", "#D97706", "#E11D48",
        "#2563EB", "#7C3AED", "#059669", "#DB2777", "#4F46E5"
    )
    val emojiOptions = listOf("", "💎", "🔥", "⚡", "🚀", "👑", "🛡️", "🌟", "💜", "🦊", "❄️")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Редактирование профиля") },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 540.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(11.dp)
            ) {
                SectionTitle("Фотографии")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = onPickAvatar, modifier = Modifier.weight(1f), shape = RoundedCornerShape(15.dp)) {
                        Icon(Icons.Outlined.AccountCircle, null)
                        Spacer(Modifier.width(4.dp))
                        Text("Фото", fontSize = 10.sp)
                    }
                    OutlinedButton(onClick = onPickVideoAvatar, modifier = Modifier.weight(1f), shape = RoundedCornerShape(15.dp)) {
                        Icon(Icons.Outlined.PlayCircleOutline, null)
                        Spacer(Modifier.width(4.dp))
                        Text("Видео", fontSize = 10.sp)
                    }
                    OutlinedButton(onClick = onPickBanner, modifier = Modifier.weight(1f), shape = RoundedCornerShape(15.dp)) {
                        Icon(Icons.Outlined.Image, null)
                        Spacer(Modifier.width(4.dp))
                        Text("Обложка", fontSize = 10.sp)
                    }
                }
                Text(
                    "Фото до 100 МБ, видеоаватар до 500 МБ. Загрузка выполняется через unsigned preset Cloudinary.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 10.sp
                )
                QInput(first, { first = it }, "Имя")
                QInput(last, { last = it }, "Фамилия")
                OutlinedTextField(
                    value = bio,
                    onValueChange = { bio = it.take(500) },
                    label = { Text("Биография") },
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                SectionTitle("Цвет шапки профиля")
                Text(
                    if (hasSuper) "Выбери один из фирменных цветов Quarta." else "Цвет шапки профиля доступен с Quarta Super.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.sp
                )
                colorOptions.chunked(5).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { hex ->
                            val swatch = Color(AndroidColor.parseColor(hex))
                            Surface(
                                onClick = { if (hasSuper) profileColor = hex },
                                enabled = hasSuper,
                                color = swatch,
                                shape = CircleShape,
                                modifier = Modifier.size(if (profileColor.equals(hex, true)) 36.dp else 31.dp)
                            ) {}
                        }
                    }
                }

                SectionTitle("Рамка аватара")
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf(
                        "none" to "Нет",
                        "violet" to "Violet",
                        "neon" to "Neon",
                        "gold" to "Gold"
                    ).forEach { (id, title) ->
                        val allowed = id == "none" || id == "violet" || hasSuper
                        FilterChip(
                            selected = profileFrame == id,
                            onClick = { if (allowed) profileFrame = id },
                            enabled = allowed,
                            label = { Text(title, fontSize = 10.sp) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                SectionTitle("Эмодзи-статус")
                Text(
                    if (hasSuper) "Значок появится рядом с именем." else "Эмодзи-статус доступен с Quarta Super.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.sp
                )
                emojiOptions.chunked(6).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        row.forEach { emoji ->
                            FilterChip(
                                selected = emojiStatus == emoji,
                                onClick = { if (hasSuper) emojiStatus = emoji },
                                enabled = hasSuper,
                                label = { Text(emoji.ifBlank { "Нет" }, fontSize = 12.sp) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        repeat(6 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }

                SectionTitle("Временный статус")
                OutlinedTextField(
                    value = customStatus,
                    onValueChange = { customStatus = it.take(60) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Текст статуса") },
                    placeholder = { Text("Например: Не беспокоить") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1 to "1 час", 24 to "1 день", 168 to "1 неделя").forEach { (hours, label) ->
                        FilterChip(
                            selected = statusHours == hours,
                            onClick = { statusHours = hours },
                            label = { Text(label, fontSize = 10.sp) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                SectionTitle("Личный канал в профиле")
                Box {
                    OutlinedButton(
                        onClick = { channelMenuExpanded = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Icon(Icons.Outlined.Campaign, null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            channels.firstOrNull { it.id == personalChannelId }?.title
                                ?: if (personalChannelId.isBlank()) "Не отображать канал" else "Выбранный канал"
                        )
                        Spacer(Modifier.weight(1f))
                        Icon(Icons.Outlined.ExpandMore, null)
                    }
                    DropdownMenu(
                        expanded = channelMenuExpanded,
                        onDismissRequest = { channelMenuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Не отображать канал") },
                            onClick = {
                                personalChannelId = ""
                                channelMenuExpanded = false
                            }
                        )
                        channels.forEach { channel ->
                            DropdownMenuItem(
                                text = { Text(channel.title.ifBlank { "Канал Quarta" }) },
                                onClick = {
                                    personalChannelId = channel.id
                                    channelMenuExpanded = false
                                }
                            )
                        }
                    }
                }
                if (channels.isEmpty()) {
                    Text("У тебя пока нет собственных каналов. Создать канал можно в разделе «Чаты».", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val expiresAt = if (customStatus.isBlank()) null
                        else System.currentTimeMillis() + statusHours * 60L * 60L * 1000L
                    onSave(
                        ProfileEditDraft(
                            firstName = first,
                            lastName = last,
                            bio = bio,
                            profileColor = if (hasSuper) profileColor else profile.profileColor,
                            emojiStatus = if (hasSuper) emojiStatus else profile.emojiStatus,
                            customStatus = customStatus.trim(),
                            customStatusExpiresAt = expiresAt,
                            personalChannelId = personalChannelId,
                            profileFrame = profileFrame
                        )
                    )
                }
            ) { Text("Готово") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}

@Composable
private fun SettingsScreen(
    profile: QuartaProfile,
    accounts: List<String>,
    accountRepository: AccountRepository,
    onProfileUpdated: (QuartaProfile) -> Unit,
    onOpenProfile: () -> Unit,
    themeMode: String,
    paletteId: String,
    onThemeModeChange: (String) -> Unit,
    onPaletteChange: (String) -> Unit,
    onAddAccount: () -> Unit,
    onSwitchAccount: (String) -> Unit,
    onSignOut: () -> Unit,
    onSignOutAll: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedSection by rememberSaveable { mutableStateOf("Аккаунты") }
    var cacheSize by remember { mutableLongStateOf(CacheCleaner.sizeBytes(context)) }
    var sessions by remember { mutableStateOf(emptyList<QuartaSession>()) }
    var sessionsLoading by remember { mutableStateOf(true) }
    var sessionsError by remember { mutableStateOf<String?>(null) }
    var sessionToRevoke by remember { mutableStateOf<QuartaSession?>(null) }
    var identityDialogOpen by remember { mutableStateOf(false) }
    var passwordDialogOpen by remember { mutableStateOf(false) }
    val currentSessionId = accountRepository.currentSessionId(profile.uid)

    fun refreshSessions() {
        scope.launch {
            sessionsLoading = true
            runCatching { accountRepository.loadSessions(profile) }
                .onSuccess {
                    sessions = it
                    sessionsError = null
                }
                .onFailure { sessionsError = it.message ?: "Не удалось получить список сессий" }
            sessionsLoading = false
        }
    }

    LaunchedEffect(profile.uid) { refreshSessions() }

    DisposableEffect(profile.uid, profile.nickname) {
        val listener = accountRepository.observeSessions(
            profile = profile,
            onChanged = {
                sessions = it
                sessionsLoading = false
                sessionsError = null
            },
            onError = {
                sessionsError = it.message ?: "Не удалось обновить список сессий"
                sessionsLoading = false
            }
        )
        onDispose { listener.remove() }
    }

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 20.dp).verticalScroll(rememberScrollState())
    ) {
        Spacer(Modifier.height(18.dp))
        Text("Настройки", color = MaterialTheme.colorScheme.onSurface, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text("Оформление, безопасность и устройство", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        Spacer(Modifier.height(16.dp))
        Surface(
            onClick = onOpenProfile,
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier.size(52.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    if (profile.avatarUrl.isNotBlank()) {
                        AsyncImage(
                            model = profile.avatarUrl,
                            contentDescription = "Аватар профиля",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Text(
                            (profile.firstName.ifBlank { profile.nickname }).take(1).uppercase(),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Мой профиль", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text(
                        listOf(profile.firstName, profile.lastName).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "@${profile.nickname}" },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text("@${profile.nickname}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                }
                Icon(Icons.Outlined.ChevronRight, "Открыть профиль", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            listOf("Аккаунты", "Оформление", "Данные").forEach { section ->
                FilterChip(
                    selected = selectedSection == section,
                    onClick = { selectedSection = section },
                    label = { Text(section) }
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        when (selectedSection) {
            "Аккаунты" -> {
                SectionTitle("Сохранённые аккаунты")
                accounts.forEach { username ->
                    AccountRow(username, username.equals(profile.nickname, true)) {
                        if (!username.equals(profile.nickname, true)) onSwitchAccount(username)
                    }
                }
                OutlinedButton(onClick = onAddAccount, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                    Icon(Icons.Outlined.PersonAdd, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Добавить аккаунт")
                }
                Text("До 5 аккаунтов на одном устройстве. У каждого аккаунта собственная Firebase-сессия.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                SectionTitle("Данные аккаунта")
                SettingsRow(Icons.Outlined.AlternateEmail, "Основное имя", "@${profile.nickname}")
                OutlinedButton(
                    onClick = { identityDialogOpen = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Outlined.Badge, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Имена пользователя")
                }
                OutlinedButton(
                    onClick = { passwordDialogOpen = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Outlined.Lock, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Изменить пароль")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle("Активные сессии")
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { refreshSessions() }) {
                        Icon(Icons.Outlined.Refresh, "Обновить сессии", tint = MaterialTheme.colorScheme.primary)
                    }
                }
                Text(
                    "Завершённые удалённо сессии автоматически выходят из аккаунта при следующем подключении.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.sp
                )
                when {
                    sessionsLoading -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    sessionsError != null -> Text(sessionsError!!, color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
                    sessions.isEmpty() -> Text("Список сессий пока пуст.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    else -> sessions.forEach { session ->
                        val isCurrent = session.id == currentSessionId
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(17.dp),
                            modifier = Modifier.fillMaxWidth().padding(bottom = 7.dp)
                        ) {
                            Row(
                                Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    if (session.platform == "Android") Icons.Outlined.Smartphone else Icons.Outlined.Devices,
                                    null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(session.deviceName, color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    val activeText = if (session.lastActiveAt > 0L)
                                        SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(session.lastActiveAt))
                                    else "Время неизвестно"
                                    Text(
                                        when {
                                            session.revoked -> "Завершена удалённо"
                                            isCurrent -> "Это устройство · $activeText"
                                            else -> "Последняя активность · $activeText"
                                        },
                                        color = if (session.revoked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 10.sp
                                    )
                                }
                                if (!isCurrent && !session.revoked) {
                                    TextButton(onClick = { sessionToRevoke = session }) {
                                        Text("Завершить", color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
                                    }
                                } else if (isCurrent && !session.revoked) {
                                    Icon(Icons.Outlined.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
                OutlinedButton(
                    onClick = onSignOut,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Icon(Icons.Outlined.Logout, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Выйти из этого аккаунта")
                }
                OutlinedButton(
                    onClick = onSignOutAll,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Icon(Icons.Outlined.Logout, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Выйти из всех аккаунтов")
                }
            }
            "Оформление" -> {
                SectionTitle("Стиль интерфейса")
                SettingsRow(Icons.Outlined.AutoAwesome, "Дизайн-система", "Material 3 Expressive")
                Text("Режим оформления", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("dark" to "Тёмная", "light" to "Светлая", "system" to "Системная").forEach { (value, label) ->
                        FilterChip(
                            selected = themeMode == value,
                            onClick = { onThemeModeChange(value) },
                            label = { Text(label, fontSize = 11.sp) },
                            leadingIcon = {
                                Icon(
                                    when (value) {
                                        "dark" -> Icons.Outlined.DarkMode
                                        "light" -> Icons.Outlined.LightMode
                                        else -> Icons.Outlined.BrightnessAuto
                                    },
                                    null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        )
                    }
                }
                SectionTitle("Цветовая палитра")
                val palettes = listOf(
                    Triple("violet", "Expressive Violet", true),
                    Triple("ocean", "Ocean Breeze", true),
                    Triple("emerald", "Mint Emerald", false),
                    Triple("rose", "Velvet Rose", false),
                    Triple("amber", "Golden Amber", false),
                    Triple("crimson", "Ruby Crimson", false),
                    Triple("cyan", "Cyber Cyan", false),
                    Triple("indigo", "Deep Indigo", false),
                    Triple("lime", "Neon Lime", false),
                    Triple("sakura", "Soft Sakura", false)
                )
                val hasSuper = profile.isOwner || profile.subscription != "free"
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    palettes.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { (id, label, free) ->
                                val allowed = free || hasSuper
                                FilterChip(
                                    selected = paletteId == id,
                                    onClick = {
                                        if (allowed) onPaletteChange(id)
                                        else Toast.makeText(context, "Эта палитра доступна с Quarta Super", Toast.LENGTH_SHORT).show()
                                    },
                                    enabled = allowed,
                                    label = { Text(label, fontSize = 10.sp) },
                                    leadingIcon = {
                                        Box(
                                            Modifier.size(12.dp).clip(CircleShape)
                                                .background(QUARTA_PALETTE_COLORS.getValue(id))
                                        )
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
                SectionTitle("Обои чатов")
                Text("Для каждой переписки можно выбрать отдельный фон. Встроенные обои: MD3 Expressive, Aurora Borealis, Warm Sunset и Minimal Tonal.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
            }
            else -> {
                SectionTitle("Хранилище")
                SettingsRow(Icons.Outlined.Storage, "Размер кеша", CacheCleaner.format(cacheSize))
                Button(
                    onClick = {
                        val cleared = CacheCleaner.clear(context)
                        cacheSize = CacheCleaner.sizeBytes(context)
                        Toast.makeText(context, "Очищено: ${CacheCleaner.format(cleared)}", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Outlined.DeleteSweep, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Очистить кеш")
                }
                Text("Удаляются только временные файлы cache/. Аккаунты, настройки и переписки не затрагиваются.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                SectionTitle("Безопасность")
                SettingsRow(Icons.Outlined.Lock, "Пароль", "Firebase Authentication")
                SettingsRow(Icons.Outlined.Devices, "Устройства", "Список в разделе «Аккаунты»")
            }
        }
    }

    if (passwordDialogOpen) {
        PasswordChangeDialog(
            profile = profile,
            repository = accountRepository,
            onDismiss = { passwordDialogOpen = false },
            onChanged = onProfileUpdated
        )
    }
    if (identityDialogOpen) {
        AccountIdentityDialog(
            profile = profile,
            repository = accountRepository,
            onDismiss = { identityDialogOpen = false },
            onProfileUpdated = onProfileUpdated
        )
    }

    sessionToRevoke?.let { session ->
        AlertDialog(
            onDismissRequest = { sessionToRevoke = null },
            title = { Text("Завершить сессию?") },
            text = { Text("Устройство «${session.deviceName}» потеряет доступ к этому аккаунту. При следующем подключении Quarta выполнит выход.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        sessionToRevoke = null
                        scope.launch {
                            runCatching { accountRepository.revokeSession(profile, session.id) }
                                .onSuccess {
                                    Toast.makeText(context, "Сессия отозвана", Toast.LENGTH_SHORT).show()
                                    refreshSessions()
                                }
                                .onFailure {
                                    Toast.makeText(context, it.message ?: "Не удалось завершить сессию", Toast.LENGTH_LONG).show()
                                }
                        }
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text("Завершить") }
            },
            dismissButton = { TextButton(onClick = { sessionToRevoke = null }) { Text("Отмена") } }
        )
    }
}

@Composable
private fun PasswordChangeDialog(
    profile: QuartaProfile,
    repository: AccountRepository,
    onDismiss: () -> Unit,
    onChanged: (QuartaProfile) -> Unit
) {
    val scope = rememberCoroutineScope()
    var oldPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var repeatPassword by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Изменить пароль") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = oldPassword,
                    onValueChange = { oldPassword = it },
                    label = { Text("Текущий пароль") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(15.dp)
                )
                OutlinedTextField(
                    value = newPassword,
                    onValueChange = { newPassword = it },
                    label = { Text("Новый пароль · от 8 символов") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(15.dp)
                )
                OutlinedTextField(
                    value = repeatPassword,
                    onValueChange = { repeatPassword = it },
                    label = { Text("Повтори новый пароль") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(15.dp)
                )
                Text(
                    "Приватный ключ E2EE будет заново зашифрован новым паролем. Переписки останутся доступны.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.sp
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 11.sp) }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && oldPassword.isNotBlank() && newPassword.length >= 8 && newPassword == repeatPassword,
                onClick = {
                    scope.launch {
                        busy = true
                        error = null
                        runCatching { repository.changePassword(profile, oldPassword, newPassword) }
                            .onSuccess {
                                onChanged(it)
                                onDismiss()
                            }
                            .onFailure { error = it.message ?: "Не удалось изменить пароль" }
                        busy = false
                    }
                }
            ) { Text("Изменить") }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text("Отмена") }
        }
    )
}

@Composable
private fun AccountIdentityDialog(
    profile: QuartaProfile,
    repository: AccountRepository,
    onDismiss: () -> Unit,
    onProfileUpdated: (QuartaProfile) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var usernames by remember(profile.uid) { mutableStateOf(profile.usernames.ifEmpty { listOf(profile.nickname) }) }
    var newUsername by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(profile.uid) {
        runCatching { repository.loadUsernames(profile) }
            .onSuccess { usernames = it }
            .onFailure { message = it.message }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Имена пользователя") },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "До пяти имён могут вести к одному аккаунту. Для входа используется любое из них и один общий пароль. Телефон не требуется.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.sp
                )
                usernames.forEach { name ->
                    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(14.dp)) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("@$name", modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                            if (name == profile.nickname) {
                                Text("Основное", color = MaterialTheme.colorScheme.primary, fontSize = 10.sp)
                            } else {
                                IconButton(
                                    onClick = {
                                        scope.launch {
                                            busy = true
                                            runCatching { repository.removeUsername(profile, name) }
                                                .onSuccess {
                                                    usernames = it
                                                    onProfileUpdated(profile.copy(usernames = it))
                                                    Toast.makeText(context, "Имя удалено", Toast.LENGTH_SHORT).show()
                                                }
                                                .onFailure { message = it.message ?: "Не удалось удалить имя" }
                                            busy = false
                                        }
                                    },
                                    enabled = !busy
                                ) { Icon(Icons.Outlined.Close, "Удалить имя", tint = MaterialTheme.colorScheme.error) }
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newUsername,
                        onValueChange = { newUsername = it.take(16).removePrefix("@") },
                        modifier = Modifier.weight(1f),
                        label = { Text("Новое имя") },
                        leadingIcon = { Text("@") },
                        singleLine = true,
                        shape = RoundedCornerShape(15.dp)
                    )
                    IconButton(
                        onClick = {
                            scope.launch {
                                busy = true
                                runCatching { repository.addUsername(profile, newUsername) }
                                    .onSuccess {
                                        usernames = it
                                        newUsername = ""
                                        onProfileUpdated(profile.copy(usernames = it))
                                        message = "Дополнительное имя добавлено"
                                    }
                                    .onFailure { message = it.message ?: "Не удалось добавить имя" }
                                busy = false
                            }
                        },
                        enabled = !busy && newUsername.isNotBlank()
                    ) { Icon(Icons.Outlined.AddCircle, "Добавить имя", tint = MaterialTheme.colorScheme.primary) }
                }
                message?.let {
                    Text(it, color = if (it.contains("не удалось") || it.contains("занято")) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary, fontSize = 11.sp)
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Готово") } }
    )
}

@Composable
private fun AccountRow(username: String, active: Boolean, onClick: () -> Unit) {
    val tint by animateColorAsState(if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, label = "account-tint")
    Surface(
        onClick = onClick,
        color = if (active) Color(0xFF352D4B) else MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).clip(CircleShape).background(Color(0xFF494165)), contentAlignment = Alignment.Center) {
                Text(username.take(1).uppercase(), color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("@$username", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                Text(if (active) "Текущий аккаунт" else "Нажмите, чтобы переключиться", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
            }
            if (active) Icon(Icons.Outlined.CheckCircle, null, tint = tint)
        }
    }
}

@Composable
private fun SettingsRow(icon: ImageVector, title: String, value: String) {
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(21.dp))
            Spacer(Modifier.width(12.dp))
            Text(title, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
        }
    }
}

@Composable
private fun SectionTitle(value: String) {
    Text(value, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(top = 14.dp, bottom = 8.dp))
}

@Composable
private fun EmptyState(icon: ImageVector, title: String, description: String) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant), shape = RoundedCornerShape(26.dp)) {
        Column(Modifier.fillMaxWidth().padding(26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
            Spacer(Modifier.height(12.dp))
            Text(title, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(description, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        }
    }
}

@Composable
private fun AddAccountDialog(onDismiss: () -> Unit, onAdd: (String, String) -> Unit) {
    var nickname by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Добавить аккаунт") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                QInput(nickname, { nickname = it }, "@username")
                OutlinedTextField(
                    value = password, onValueChange = { password = it },
                    label = { Text("Пароль") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true, shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = { TextButton(onClick = { onAdd(nickname, password) }) { Text("Войти") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}
