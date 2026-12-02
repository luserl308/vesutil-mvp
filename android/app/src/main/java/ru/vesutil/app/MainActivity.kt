package ru.vesutil.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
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
                                    offer.imageUrl?.let { AsyncImage(model = ApiClient.absoluteUrl(it), contentDescription = "Фотография предложения", modifier = Modifier.fillMaxWidth().height(170.dp)) }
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
                else -> CompanyDashboard(authenticated = authenticated, onLogin = { tab = 1 }, modifier = Modifier.padding(padding))
            }
        }
    }
}


@Composable
private fun CompanyDashboard(authenticated: Boolean, onLogin: () -> Unit, modifier: Modifier = Modifier) {
    var company by remember { mutableStateOf<Company?>(null) }
    var branches by remember { mutableStateOf<List<Branch>>(emptyList()) }
    var offers by remember { mutableStateOf<List<ManagedOffer>>(emptyList()) }
    var options by remember { mutableStateOf(CompanyOptions()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var legalName by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }
    var taxId by remember { mutableStateOf("") }
    var branchName by remember { mutableStateOf("") }
    var branchAddress by remember { mutableStateOf("") }
    var branchCity by remember { mutableStateOf("") }
    var offerTitle by remember { mutableStateOf("") }
    var offerDescription by remember { mutableStateOf("") }
    var offerSlug by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf("material") }
    var branchId by remember { mutableStateOf("") }
    var editingOfferId by remember { mutableStateOf("") }
    var editOfferTitle by remember { mutableStateOf("") }
    var editOfferDescription by remember { mutableStateOf("") }
    var editOfferPrice by remember { mutableStateOf("") }
    var imageTargetOfferId by remember { mutableStateOf("") }
    suspend fun refresh() {
        val api = ApiClient.api
        val result = api.company()
        company = result.company
        branches = result.branches
        legalName = result.company?.legalName.orEmpty()
        displayName = result.company?.displayName.orEmpty()
        taxId = result.company?.taxId.orEmpty()
        offers = api.managedOffers().data
        options = api.companyOptions()
        if (branchId.isBlank()) branchId = branches.firstOrNull()?.id.orEmpty()
    }
    val context = LocalContext.current
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null && imageTargetOfferId.isNotBlank()) {
            val targetId = imageTargetOfferId
            kotlinx.coroutines.MainScope().launch {
                busy = true
                try {
                    val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw IllegalStateException("Не удалось прочитать фотографию")
                    if (bytes.size > 8 * 1024 * 1024) throw IllegalArgumentException("Фотография должна быть не больше 8 МБ")
                    val ext = when (mime) { "image/png" -> "png"; "image/webp" -> "webp"; else -> "jpg" }
                    val body = bytes.toRequestBody(mime.toMediaType())
                    val part = MultipartBody.Part.createFormData("file", "vesutil-photo.$ext", body)
                    val result = ApiClient.api.uploadOfferImage(targetId, part)
                    if (result.error != null) error = result.error else { refresh(); message = "Фотография загружена" }
                } catch (e: Exception) { error = e.message ?: "Не удалось загрузить фотографию" }
                finally { busy = false; imageTargetOfferId = "" }
            }
        }
    }

    LaunchedEffect(authenticated) {
        if (authenticated) {
            busy = true
            try { refresh() } catch (e: Exception) { error = e.message ?: "Не удалось загрузить кабинет" }
            finally { busy = false }
        }
    }

    if (!authenticated) {
        Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Для управления компанией войдите в аккаунт.")
            Button(onClick = onLogin) { Text("Перейти ко входу") }
        }
        return
    }

    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Кабинет компании", style = MaterialTheme.typography.headlineSmall)
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }

        if (company == null) {
            Text("Создать компанию", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(legalName, { legalName = it }, Modifier.fillMaxWidth(), label = { Text("Юридическое название") })
            OutlinedTextField(displayName, { displayName = it }, Modifier.fillMaxWidth(), label = { Text("Название в каталоге") })
            OutlinedTextField(taxId, { taxId = it }, Modifier.fillMaxWidth(), label = { Text("ИНН (необязательно)") })
            Button(enabled = !busy && legalName.isNotBlank(), onClick = {
                kotlinx.coroutines.MainScope().launch {
                    busy = true
                    try {
                        val result = ApiClient.api.createCompany(mapOf("legalName" to legalName, "displayName" to displayName.ifBlank { legalName }, "taxId" to taxId))
                        if (result.error != null) error = result.error else { message = "Компания создана"; refresh() }
                    } catch (e: Exception) { error = e.message }
                    finally { busy = false }
                }
            }) { Text("Создать компанию") }
        } else {
            Text(company?.displayName.orEmpty(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("Роль: " + (company?.role ?: "участник"))
            Text("Статус компании: " + when (company?.status) { "active" -> "опубликована"; "paused" -> "приостановлена"; else -> "черновик" })
            if (company?.role == "owner" || company?.role == "admin") {
                if (company?.status != "active") {
                    Button(enabled = !busy, onClick = {
                        kotlinx.coroutines.MainScope().launch {
                            busy = true
                            try {
                                val result = ApiClient.api.updateCompany(mapOf("status" to "active"))
                                if (result.error != null) error = result.error else { refresh(); message = "Компания опубликована. Теперь можно активировать филиалы." }
                            } catch (e: Exception) { error = e.message }
                            finally { busy = false }
                        }
                    }) { Text("Опубликовать компанию") }
                } else {
                    TextButton(enabled = !busy, onClick = {
                        kotlinx.coroutines.MainScope().launch {
                            busy = true
                            try {
                                val result = ApiClient.api.updateCompany(mapOf("status" to "paused"))
                                if (result.error != null) error = result.error else { refresh(); message = "Компания приостановлена" }
                            } catch (e: Exception) { error = e.message }
                            finally { busy = false }
                        }
                    }) { Text("Приостановить компанию") }
                }
            }
            OutlinedTextField(displayName, { displayName = it }, Modifier.fillMaxWidth(), label = { Text("Название компании") })
            OutlinedTextField(legalName, { legalName = it }, Modifier.fillMaxWidth(), label = { Text("Юридическое название") })
            OutlinedTextField(taxId, { taxId = it }, Modifier.fillMaxWidth(), label = { Text("ИНН") })
            Button(enabled = !busy, onClick = {
                kotlinx.coroutines.MainScope().launch {
                    busy = true
                    try {
                        val result = ApiClient.api.updateCompany(mapOf("legalName" to legalName, "displayName" to displayName, "taxId" to taxId))
                        if (result.error != null) error = result.error else message = "Профиль сохранён"
                    } catch (e: Exception) { error = e.message }
                    finally { busy = false }
                }
            }) { Text("Сохранить профиль") }

            HorizontalDivider()
            Text("Филиалы", style = MaterialTheme.typography.titleLarge)
            branches.forEach { branch ->
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(branch.name, fontWeight = FontWeight.SemiBold)
                        Text(branch.address + ", " + branch.city, style = MaterialTheme.typography.bodySmall)
                        Text("Статус: " + when (branch.status) { "active" -> "активен"; "paused" -> "приостановлен"; else -> "черновик" }, style = MaterialTheme.typography.bodySmall)
                        if ((company?.role == "owner" || company?.role == "admin") && company?.status == "active") {
                            TextButton(enabled = !busy, onClick = {
                                kotlinx.coroutines.MainScope().launch {
                                    busy = true
                                    try {
                                        val next = if (branch.status == "active") "paused" else "active"
                                        val result = ApiClient.api.updateBranch(mapOf("branchId" to branch.id, "status" to next))
                                        if (result.error != null) error = result.error else { refresh(); message = "Статус филиала обновлён" }
                                    } catch (e: Exception) { error = e.message }
                                    finally { busy = false }
                                }
                            }) { Text(if (branch.status == "active") "Приостановить филиал" else "Активировать филиал") }
                        }
                        TextButton(onClick = { branchId = branch.id }) { Text(if (branchId == branch.id) "Выбран" else "Выбрать для предложения") }
                    }
                }
            }
            Text("Добавить филиал", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(branchName, { branchName = it }, Modifier.fillMaxWidth(), label = { Text("Название филиала") })
            OutlinedTextField(branchAddress, { branchAddress = it }, Modifier.fillMaxWidth(), label = { Text("Адрес") })
            OutlinedTextField(branchCity, { branchCity = it }, Modifier.fillMaxWidth(), label = { Text("Город") })
            Button(enabled = !busy && branchName.isNotBlank() && branchAddress.isNotBlank() && branchCity.isNotBlank(), onClick = {
                kotlinx.coroutines.MainScope().launch {
                    busy = true
                    try {
                        val result = ApiClient.api.createBranch(mapOf("name" to branchName, "address" to branchAddress, "city" to branchCity))
                        if (result.error != null) error = result.error else {
                            branchName = ""; branchAddress = ""; branchCity = ""; branchId = result.id.orEmpty()
                            refresh(); message = "Филиал добавлен"
                        }
                    } catch (e: Exception) { error = e.message }
                    finally { busy = false }
                }
            }) { Text("Добавить филиал") }

            HorizontalDivider()
            Text("Предложения", style = MaterialTheme.typography.titleLarge)
            if (company?.status != "active" || branches.none { it.status == "active" })
                Text("Чтобы предложение появилось в публичном каталоге, опубликуйте компанию и активируйте нужный филиал.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
            offers.forEach { offer ->
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        offer.imageUrl?.let { AsyncImage(model = ApiClient.absoluteUrl(it), contentDescription = "Фотография предложения", modifier = Modifier.fillMaxWidth().height(170.dp)) }
                        Text(offer.title, fontWeight = FontWeight.SemiBold)
                        Text((offer.category ?: "") + " • " + offer.status, style = MaterialTheme.typography.bodySmall)
                        TextButton(enabled = !busy, onClick = { imageTargetOfferId = offer.id; imagePicker.launch("image/*") }) { Text(if (offer.imageUrl == null) "Добавить фотографию" else "Обновить фотографию") }
                        TextButton(onClick = {
                            kotlinx.coroutines.MainScope().launch {
                                try {
                                    val nextStatus = if (offer.status == "published") "paused" else "published"
                                    val result = ApiClient.api.updateOffer(mapOf("offerId" to offer.id, "status" to nextStatus))
                                    if (result.error != null) error = result.error else { refresh(); message = "Статус предложения обновлён" }
                                } catch (e: Exception) { error = e.message }
                            }
                        }) { Text(if (offer.status == "published") "Приостановить" else "Опубликовать") }
                        TextButton(onClick = {
                            editingOfferId = offer.id
                            editOfferTitle = offer.title
                            editOfferDescription = offer.description.orEmpty()
                            editOfferPrice = offer.priceMin?.toString().orEmpty()
                        }) { Text("Редактировать") }
                    }
                }
            }

            if (editingOfferId.isNotBlank()) {
                HorizontalDivider()
                Text("Редактирование предложения", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(editOfferTitle, { editOfferTitle = it }, Modifier.fillMaxWidth(), label = { Text("Название") })
                OutlinedTextField(editOfferDescription, { editOfferDescription = it }, Modifier.fillMaxWidth(), label = { Text("Описание") })
                OutlinedTextField(editOfferPrice, { editOfferPrice = it }, Modifier.fillMaxWidth(), label = { Text("Цена от") })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = !busy && editOfferTitle.isNotBlank(), onClick = {
                        kotlinx.coroutines.MainScope().launch {
                            busy = true
                            try {
                                val payload = mutableMapOf<String, Any>("offerId" to editingOfferId, "title" to editOfferTitle, "description" to editOfferDescription)
                                editOfferPrice.toDoubleOrNull()?.let { payload["priceMin"] = it; payload["priceType"] = "from" }
                                val result = ApiClient.api.updateOffer(payload)
                                if (result.error != null) error = result.error else { editingOfferId = ""; refresh(); message = "Предложение обновлено" }
                            } catch (e: Exception) { error = e.message }
                            finally { busy = false }
                        }
                    }) { Text("Сохранить") }
                    TextButton(onClick = { editingOfferId = "" }) { Text("Отмена") }
                }
            }
            Text("Новое предложение", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = kind == "material", onClick = { kind = "material"; offerSlug = "" }, label = { Text("Материал") })
                FilterChip(selected = kind == "service", onClick = { kind = "service"; offerSlug = "" }, label = { Text("Услуга") })
            }
            val choices = if (kind == "material") options.materials else options.services
            choices.forEach { choice ->
                FilterChip(selected = offerSlug == choice.slug, onClick = { offerSlug = choice.slug }, label = { Text(choice.name) })
            }
            OutlinedTextField(offerTitle, { offerTitle = it }, Modifier.fillMaxWidth(), label = { Text("Название предложения") })
            OutlinedTextField(offerDescription, { offerDescription = it }, Modifier.fillMaxWidth(), label = { Text("Описание") })
            OutlinedTextField(price, { price = it }, Modifier.fillMaxWidth(), label = { Text("Цена от (необязательно)") })
            Button(enabled = !busy && branchId.isNotBlank() && offerSlug.isNotBlank() && offerTitle.isNotBlank(), onClick = {
                kotlinx.coroutines.MainScope().launch {
                    busy = true
                    try {
                        val payload = mutableMapOf<String, Any>("branchId" to branchId, "kind" to kind, "title" to offerTitle, "description" to offerDescription)
                        if (kind == "material") payload["materialSlug"] = offerSlug else payload["serviceSlug"] = offerSlug
                        price.toDoubleOrNull()?.let { payload["priceMin"] = it; payload["priceType"] = "from" }
                        val result = ApiClient.api.createOffer(payload)
                        if (result.error != null) error = result.error else {
                            offerTitle = ""; offerDescription = ""; price = ""; refresh(); message = "Черновик предложения создан"
                        }
                    } catch (e: Exception) { error = e.message ?: "Не удалось создать предложение" }
                    finally { busy = false }
                }
            }) { Text("Создать черновик") }
        }
    }
}
