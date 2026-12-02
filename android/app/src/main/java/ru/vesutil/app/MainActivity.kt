package ru.vesutil.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import ru.vesutil.app.data.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { VesutilApp() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VesutilApp() {
    var tab by remember { mutableStateOf(0) }
    var kind by remember { mutableStateOf("material") }
    var query by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("") }
    var offers by remember { mutableStateOf<List<Offer>>(emptyList()) }
    var categories by remember { mutableStateOf<List<Category>>(emptyList()) }
    var selectedCategory by remember { mutableStateOf("") }
    var user by remember { mutableStateOf<User?>(null) }
    var authenticated by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var authMode by remember { mutableStateOf("login") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }

    suspend fun loadCatalog() {
        loading = true; error = null
        try {
            val api = ApiClient.api
            val result = api.offers(kind, query.ifBlank { null }, city.ifBlank { null }, selectedCategory.ifBlank { null })
            offers = result.data.orEmpty()
            categories = api.categories(kind).data.orEmpty()
            if (result.meta?.demo == true) notice = "Демонстрационные данные — цены не являются коммерческими предложениями."
        } catch (e: Exception) { error = e.message ?: "Не удалось загрузить каталог" }
        finally { loading = false }
    }
    suspend fun loadMe() {
        try { val result = ApiClient.api.me(); authenticated = result.authenticated; user = result.user }
        catch (_: Exception) { authenticated = false; user = null }
    }

    LaunchedEffect(kind, query, city, selectedCategory) { loadCatalog() }
    LaunchedEffect(Unit) { loadMe() }

    MaterialTheme(colorScheme = lightColorScheme(primary = androidx.compose.ui.graphics.Color(0xFF176B54), secondary = androidx.compose.ui.graphics.Color(0xFF79A995))) {
        Scaffold(
            topBar = { TopAppBar(title = { Text("Vesutil", fontWeight = FontWeight.Bold) }, actions = { IconButton(onClick = { /* reload through state */ query = query }) { Icon(Icons.Default.Refresh, "Обновить") } }) },
            bottomBar = {
                NavigationBar {
                    NavigationBarItem(selected = tab == 0, onClick = { tab = 0 }, icon = { Icon(Icons.Default.Search, null) }, label = { Text("Каталог") })
                    NavigationBarItem(selected = tab == 1, onClick = { tab = 1 }, icon = { Icon(Icons.Default.Person, null) }, label = { Text("Аккаунт") })
                    NavigationBarItem(selected = tab == 2, onClick = { tab = 2 }, icon = { Icon(Icons.Default.Business, null) }, label = { Text("Компания") })
                }
            }
        ) { padding ->
            when (tab) {
                0 -> Column(Modifier.padding(padding).fillMaxSize().padding(16.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = kind == "material", onClick = { kind = "material"; selectedCategory = "" }, label = { Text("Материалы") })
                        FilterChip(selected = kind == "service", onClick = { kind = "service"; selectedCategory = "" }, label = { Text("Услуги") })
                    }
                    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Поиск по каталогу") }, leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true)
                    OutlinedTextField(city, { city = it }, Modifier.fillMaxWidth(), label = { Text("Город") }, singleLine = true)
                    if (categories.isNotEmpty()) {
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(selected = selectedCategory.isBlank(), onClick = { selectedCategory = "" }, label = { Text("Все") })
                            categories.forEach { c -> FilterChip(selected = selectedCategory == c.slug, onClick = { selectedCategory = c.slug ?: "" }, label = { Text(c.name) }) }
                        }
                    }
                    if (notice != null) Text(notice!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(offers) { offer ->
                            ElevatedCard(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Text(offer.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    Text(offer.category + " • " + offer.location, style = MaterialTheme.typography.bodySmall)
                                    Text(offer.priceLabel + (offer.unit?.let { " / $it" } ?: ""), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                    if (offer.description.isNotBlank()) Text(offer.description, style = MaterialTheme.typography.bodyMedium)
                                    if (offer.pickupAvailable) AssistChip(onClick = {}, label = { Text("Есть вывоз") })
                                }
                            }
                        }
                    }
                }
                1 -> Column(Modifier.padding(padding).fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (authenticated) {
                        Text("Личный кабинет", style = MaterialTheme.typography.headlineSmall)
                        Text(user?.displayName.orEmpty(), style = MaterialTheme.typography.titleLarge)
                        Text(user?.email.orEmpty())
                        Text("Статус: " + (user?.status ?: "активен"))
                        Button(onClick = { kotlinx.coroutines.MainScope().launch { try { ApiClient.api.logout(); authenticated = false; user = null } catch (e: Exception) { error = e.message } } }) { Text("Выйти") }
                    } else {
                        Text(if (authMode == "login") "Вход" else "Регистрация", style = MaterialTheme.typography.headlineSmall)
                        if (authMode == "register") OutlinedTextField(displayName, { displayName = it }, Modifier.fillMaxWidth(), label = { Text("Имя") })
                        OutlinedTextField(email, { email = it }, Modifier.fillMaxWidth(), label = { Text("Email") })
                        OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text("Пароль (от 12 символов)") })
                        Button(onClick = {
                            kotlinx.coroutines.MainScope().launch {
                                loading = true; error = null
                                try {
                                    val result = if (authMode == "login") ApiClient.api.login(mapOf("email" to email, "password" to password))
                                    else ApiClient.api.register(mapOf("email" to email, "password" to password, "displayName" to displayName))
                                    if (result.error != null) error = result.error
                                    else if (authMode == "register") notice = result.message
                                    else { loadMe(); authenticated = true; tab = 1 }
                                } catch (e: Exception) { error = e.message ?: "Ошибка запроса" }
                                finally { loading = false }
                            }
                        }, enabled = !loading && email.isNotBlank() && password.isNotBlank()) { Text(if (authMode == "login") "Войти" else "Зарегистрироваться") }
                        TextButton(onClick = { authMode = if (authMode == "login") "register" else "login" }) { Text(if (authMode == "login") "Создать аккаунт" else "Уже есть аккаунт? Войти") }
                        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        notice?.let { Text(it) }
                    }
                }
                else -> Column(Modifier.padding(padding).fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Кабинет компании", style = MaterialTheme.typography.headlineSmall)
                    if (!authenticated) {
                        Text("Войдите или зарегистрируйтесь, чтобы продолжить.")
                        Button(onClick = { tab = 1 }) { Text("Перейти ко входу") }
                    } else {
                        Text("Аккаунт: " + (user?.displayName ?: user?.email.orEmpty()))
                        Text("Экран управления компанией подключается к серверным методам кабинета. Сейчас в публичном API репозитория доступны каталог и авторизация; безопасные методы CRUD филиалов и предложений ещё требуется добавить.")
                        Text("Следующий этап: филиалы, создание и редактирование предложений, цены, минимальные объёмы, условия и история изменений.")
                    }
                }
            }
        }
    }
}
