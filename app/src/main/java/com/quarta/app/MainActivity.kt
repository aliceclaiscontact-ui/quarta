package com.quarta.app

import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quarta.app.data.AccountRepository
import com.quarta.app.data.CacheCleaner
import com.quarta.app.data.QuartaProfile
import kotlinx.coroutines.launch

private val QViolet = Color(0xFFB9ACFF)
private val QDark = Color(0xFF111018)
private val QSurface = Color(0xFF1B1924)
private val QCard = Color(0xFF24212F)
private val QMuted = Color(0xFFB8B2C6)
private val QText = Color(0xFFF3F0FA)
private val QLine = Color(0xFF3B3748)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { QuartaTheme { QuartaRoot() } }
    }
}

@Composable
private fun QuartaTheme(content: @Composable () -> Unit) {
    val colors = darkColorScheme(
        primary = QViolet,
        onPrimary = Color(0xFF28176D),
        primaryContainer = Color(0xFF3D2D77),
        onPrimaryContainer = Color(0xFFE8E1FF),
        secondary = Color(0xFFD3C5EA),
        background = QDark,
        surface = QSurface,
        surfaceVariant = QCard,
        onSurface = QText,
        onSurfaceVariant = QMuted,
        outline = QLine,
        error = Color(0xFFFFB4AB)
    )
    MaterialTheme(colorScheme = colors, typography = Typography(), content = content)
}

private enum class MainTab(val title: String, val icon: ImageVector) {
    Chats("Чаты", Icons.Outlined.ChatBubbleOutline),
    Contacts("Контакты", Icons.Outlined.PeopleAlt),
    Search("Поиск", Icons.Outlined.Search),
    Profile("Профиль", Icons.Outlined.PersonOutline),
    Settings("Настройки", Icons.Outlined.Settings)
}

@Composable
private fun QuartaRoot() {
    val context = LocalContext.current
    val repository = remember { AccountRepository(context) }
    val scope = rememberCoroutineScope()
    var profile by remember { mutableStateOf<QuartaProfile?>(null) }
    var savedAccounts by remember { mutableStateOf(repository.savedAccounts()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var tab by rememberSaveable { mutableStateOf(MainTab.Chats) }
    var addAccountDialog by remember { mutableStateOf(false) }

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

    Scaffold(
        containerColor = QDark,
        bottomBar = {
            NavigationBar(containerColor = QSurface, contentColor = QText, tonalElevation = 0.dp) {
                MainTab.entries.forEach { item ->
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
                        label = { Text(item.title, fontSize = 10.sp) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = QViolet,
                            selectedTextColor = QViolet,
                            indicatorColor = Color(0xFF352D4B),
                            unselectedIconColor = QMuted,
                            unselectedTextColor = QMuted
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
                MainTab.Chats -> ChatsScreen(profile!!)
                MainTab.Contacts -> SimpleListScreen("Контакты", "Ваши контакты Quarta появятся здесь.", Icons.Outlined.PeopleAlt)
                MainTab.Search -> SearchScreen()
                MainTab.Profile -> ProfileScreen(
                    profile = profile!!,
                    onSave = { first, last, bio ->
                        scope.launch {
                            runCatching { repository.updateProfile(profile!!, first, last, bio) }
                                .onSuccess { profile = it; Toast.makeText(context, "Профиль сохранён", Toast.LENGTH_SHORT).show() }
                                .onFailure { Toast.makeText(context, it.message ?: "Ошибка сохранения", Toast.LENGTH_LONG).show() }
                        }
                    }
                )
                MainTab.Settings -> SettingsScreen(
                    profile = profile!!,
                    accounts = savedAccounts,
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

    Box(Modifier.fillMaxSize().background(QDark).padding(24.dp), contentAlignment = Alignment.Center) {
        Column(verticalArrangement = Arrangement.spacedBy(15.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.size(72.dp).clip(RoundedCornerShape(24.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF7664D8), Color(0xFF342B58)))),
                contentAlignment = Alignment.Center
            ) { Text("Q", color = Color.White, fontSize = 35.sp, fontWeight = FontWeight.Black) }
            Text("quarta", fontSize = 31.sp, fontWeight = FontWeight.Bold, color = QText)
            Text(if (register) "Создание аккаунта" else "Рады снова видеть", color = QMuted)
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
            Text("До 5 аккаунтов на одном устройстве", color = QMuted, fontSize = 11.sp)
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
private fun ChatsScreen(profile: QuartaProfile) {
    Column(Modifier.fillMaxSize().background(QDark).padding(horizontal = 22.dp)) {
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Quarta", color = QText, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Text("Привет, ${profile.firstName}", color = QMuted, fontSize = 13.sp)
            }
            IconButton(onClick = {}) { Icon(Icons.Outlined.EditNote, "Новое сообщение", tint = QViolet) }
            IconButton(onClick = {}) { Icon(Icons.Outlined.Add, "Создать", tint = QViolet) }
        }
        Spacer(Modifier.height(22.dp))
        Card(colors = CardDefaults.cardColors(containerColor = QCard), shape = RoundedCornerShape(26.dp)) {
            Column(Modifier.fillMaxWidth().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Outlined.Forum, null, tint = QViolet, modifier = Modifier.size(38.dp))
                Spacer(Modifier.height(12.dp))
                Text("Пока тихо", color = QText, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                Text("Ваши чаты, группы и каналы будут отображаться здесь.", color = QMuted, fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            AssistChip(onClick = {}, label = { Text("Новая группа") }, leadingIcon = { Icon(Icons.Outlined.Groups, null) })
            AssistChip(onClick = {}, label = { Text("Канал") }, leadingIcon = { Icon(Icons.Outlined.Campaign, null) })
        }
    }
}

@Composable
private fun SimpleListScreen(title: String, description: String, icon: ImageVector) {
    Column(Modifier.fillMaxSize().background(QDark).padding(24.dp)) {
        Text(title, color = QText, fontSize = 27.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(18.dp))
        EmptyState(icon, title, description)
    }
}

@Composable
private fun SearchScreen() {
    var query by rememberSaveable { mutableStateOf("") }
    Column(Modifier.fillMaxSize().background(QDark).padding(22.dp)) {
        Text("Поиск", color = QText, fontSize = 27.sp, fontWeight = FontWeight.Bold)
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
private fun ProfileScreen(
    profile: QuartaProfile,
    onSave: (String, String, String) -> Unit
) {
    var editorOpen by remember { mutableStateOf(false) }
    val bannerColor = remember(profile.profileColor) {
        runCatching { Color(AndroidColor.parseColor(profile.profileColor)) }
            .getOrDefault(Color(0xFF527C99))
    }
    Column(Modifier.fillMaxSize().background(QDark)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(16.dp))
            Box(
                Modifier.fillMaxWidth().height(148.dp).clip(RoundedCornerShape(30.dp))
                    .background(Brush.linearGradient(listOf(bannerColor, bannerColor.copy(alpha = 0.82f), Color(0xFF2D2843))))
            )
            Row(
                Modifier.fillMaxWidth().offset(y = (-42).dp).padding(horizontal = 18.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    Modifier.size(86.dp).clip(CircleShape).background(bannerColor)
                        .padding(4.dp).clip(CircleShape).background(Color(0xFF29263A)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(profile.displayName.take(1).uppercase(), color = QText, fontSize = 29.sp, fontWeight = FontWeight.Bold)
                }
                if (profile.isOwner) BadgePill("QUARTA OWNER")
                else if (profile.subscription != "free") BadgePill(profile.subscription.uppercase())
            }
            Card(
                modifier = Modifier.fillMaxWidth().offset(y = (-26).dp),
                colors = CardDefaults.cardColors(containerColor = QCard),
                shape = RoundedCornerShape(26.dp)
            ) {
                Column(Modifier.fillMaxWidth().padding(20.dp)) {
                    Row(verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f)) {
                            Text(profile.displayName, color = QText, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(5.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFF5AD48A)))
                                Spacer(Modifier.width(7.dp))
                                Text("Профиль Quarta", color = QMuted, fontSize = 12.sp)
                            }
                        }
                        IconButton(onClick = { editorOpen = true }) {
                            Icon(Icons.Outlined.Edit, "Редактировать профиль", tint = QViolet)
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    ProfileField("Имя пользователя", "@${profile.nickname}")
                    Spacer(Modifier.height(12.dp))
                    ProfileField("Биография", profile.bio.ifBlank { "Описание не указано" })
                    if (profile.customStatus.isNotBlank()) {
                        Spacer(Modifier.height(12.dp))
                        ProfileField("Статус", profile.customStatus)
                    }
                    if (profile.personalChannelId.isNotBlank()) {
                        Spacer(Modifier.height(12.dp))
                        ProfileField("Личный канал", profile.personalChannelId)
                    }
                }
            }
        }
    }
    if (editorOpen) {
        ProfileEditorDialog(
            profile = profile,
            onDismiss = { editorOpen = false },
            onSave = { first, last, bio ->
                onSave(first, last, bio)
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
            Text(label.uppercase(), color = QMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
            Spacer(Modifier.height(4.dp))
            Text(value, color = QText, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun ProfileEditorDialog(
    profile: QuartaProfile,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit
) {
    var first by remember { mutableStateOf(profile.firstName) }
    var last by remember { mutableStateOf(profile.lastName) }
    var bio by remember { mutableStateOf(profile.bio) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Редактирование профиля") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                QInput(first, { first = it }, "Имя")
                QInput(last, { last = it }, "Фамилия")
                OutlinedTextField(
                    value = bio, onValueChange = { bio = it },
                    label = { Text("Биография") }, minLines = 3,
                    shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(first, last, bio) }) { Text("Готово") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}

@Composable
private fun SettingsScreen(
    profile: QuartaProfile,
    accounts: List<String>,
    onAddAccount: () -> Unit,
    onSwitchAccount: (String) -> Unit,
    onSignOut: () -> Unit,
    onSignOutAll: () -> Unit
) {
    val context = LocalContext.current
    var selectedSection by rememberSaveable { mutableStateOf("Аккаунты") }
    var cacheSize by remember { mutableLongStateOf(CacheCleaner.sizeBytes(context)) }

    Column(Modifier.fillMaxSize().background(QDark).padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(18.dp))
        Text("Настройки", color = QText, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text("Оформление, безопасность и устройство", color = QMuted, fontSize = 12.sp)
        Spacer(Modifier.height(16.dp))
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
                Text("До 5 аккаунтов на одном устройстве. У каждого аккаунта собственная Firebase-сессия.", color = QMuted, fontSize = 11.sp)
                SectionTitle("Данные аккаунта")
                SettingsRow(Icons.Outlined.AlternateEmail, "Имя пользователя", "@${profile.nickname}")
                SettingsRow(Icons.Outlined.PhoneIphone, "Номер телефона", profile.phoneNumber.ifBlank { "Не привязан" })
                Text("Номер телефона будет добавляться только после SMS-подтверждения. Неподтверждённые номера не сохраняются.", color = QMuted, fontSize = 11.sp)
                SectionTitle("Сессии")
                SettingsRow(Icons.Outlined.Smartphone, "Это устройство", "Активная сессия")
                Text("Сейчас отображается локальная сессия этого устройства. Управление другими устройствами и удалённое завершение ещё не подключены.", color = QMuted, fontSize = 11.sp)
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
                SectionTitle("Оформление Quarta")
                SettingsRow(Icons.Outlined.Palette, "Стиль", "Material 3 Expressive")
                SettingsRow(Icons.Outlined.ColorLens, "Основной цвет", "Violet")
                SettingsRow(Icons.Outlined.DarkMode, "Режим", "Тёмный")
                SettingsRow(Icons.Outlined.Wallpaper, "Обои чатов", "На этапе экрана чата")
                Text("Переключатель светлой темы и редактор обоев будут подключены вместе с полной системой тем.", color = QMuted, fontSize = 11.sp)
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
                Text("Удаляются только временные файлы cache/. Аккаунты, настройки и переписки не затрагиваются.", color = QMuted, fontSize = 11.sp)
                SectionTitle("Безопасность")
                SettingsRow(Icons.Outlined.Lock, "Пароль", "Firebase Authentication")
                SettingsRow(Icons.Outlined.Devices, "Устройства", "Будет подключено в разделе сессий")
            }
        }
    }
}

@Composable
private fun AccountRow(username: String, active: Boolean, onClick: () -> Unit) {
    val tint by animateColorAsState(if (active) QViolet else QMuted, label = "account-tint")
    Surface(
        onClick = onClick,
        color = if (active) Color(0xFF352D4B) else QCard,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).clip(CircleShape).background(Color(0xFF494165)), contentAlignment = Alignment.Center) {
                Text(username.take(1).uppercase(), color = QText, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("@$username", color = QText, fontWeight = FontWeight.SemiBold)
                Text(if (active) "Текущий аккаунт" else "Нажмите, чтобы переключиться", color = QMuted, fontSize = 11.sp)
            }
            if (active) Icon(Icons.Outlined.CheckCircle, null, tint = tint)
        }
    }
}

@Composable
private fun SettingsRow(icon: ImageVector, title: String, value: String) {
    Surface(color = QCard, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = QViolet, modifier = Modifier.size(21.dp))
            Spacer(Modifier.width(12.dp))
            Text(title, color = QText, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Text(value, color = QMuted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun SectionTitle(value: String) {
    Text(value, color = QText, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(top = 14.dp, bottom = 8.dp))
}

@Composable
private fun EmptyState(icon: ImageVector, title: String, description: String) {
    Card(colors = CardDefaults.cardColors(containerColor = QCard), shape = RoundedCornerShape(26.dp)) {
        Column(Modifier.fillMaxWidth().padding(26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, tint = QViolet, modifier = Modifier.size(36.dp))
            Spacer(Modifier.height(12.dp))
            Text(title, color = QText, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(description, color = QMuted, fontSize = 12.sp)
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
