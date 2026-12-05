package com.hakum.customer

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import com.hakum.customer.data.local.*
import com.hakum.customer.data.model.Snapshot
import com.hakum.customer.data.repository.CustomerRepository
import com.hakum.customer.data.remote.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.postgrest.from
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.LocalDate

data class CustomerUiState(
    val data: Snapshot? = null,
    val preferences: Preferences = Preferences()
)

@OptIn(ExperimentalCoroutinesApi::class)
class CustomerViewModel(
    application: Application
) : AndroidViewModel(application) {

    private val app = application

    private val openedDatabases =
        mutableListOf<HakumDatabase>()

    private fun openDatabase(filename: String): HakumDatabase =
        Room.databaseBuilder(
            app,
            HakumDatabase::class.java,
            filename
        ).build().also {
            openedDatabases.add(it)
        }

    // Original offline demo database
    private val demoRepository = CustomerRepository(
        openDatabase("hakum-customer.db")
    )

    private val activeRepository =
        MutableStateFlow(demoRepository)

    private val customerRepositories =
        mutableMapOf<String, CustomerRepository>()

    // Tracks whether the current customer uses Supabase
    private var activeCloudUserId: String? = null

    val repository: CustomerRepository
        get() = activeRepository.value

    val preferences = PreferenceStore(application)

    private val notices =
        Channel<String>(Channel.BUFFERED)

    val messages = notices.receiveAsFlow()

    private val initialized = MutableStateFlow(false)

    val state = combine(
        activeRepository.flatMapLatest {
            it.changes
        },
        preferences.state,
        initialized
    ) { data, prefs, ready ->
        CustomerUiState(
            if (ready) data else null,
            prefs
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        CustomerUiState()
    )

    init {
        viewModelScope.launch {
            try {
                // Require login after restarting
                preferences.session(false)
                demoRepository.seed()
            } catch (e: Exception) {
                notices.send(
                    e.message ?: "Unable to load saved data."
                )
            } finally {
                initialized.value = true
            }
        }
    }

    fun action(
        success: String = "",
        block: suspend () -> Unit
    ) {
        viewModelScope.launch {
            try {
                block()

                if (success.isNotEmpty()) {
                    notices.send(success)
                }
            } catch (e: Exception) {
                notices.send(
                    e.message ?: "Unable to finish. Try again."
                )
            }
        }
    }

    // SUPABASE LOGIN
    fun login(email: String, password: String) {
        action("Signed in successfully!") {

            val supabase = SupabaseClient.client

            supabase.auth.signInWith(Email) {
                this.email = email.trim()
                this.password = password
            }

            val user = requireNotNull(
                supabase.auth.currentUserOrNull()
            ) {
                "Unable to retrieve the signed-in user."
            }

            val profile = supabase.from("profiles")
                .select {
                    filter {
                        eq("id", user.id)
                    }
                }
                .decodeSingle<JsonObject>()

            val fullName = profile["full_name"]
                ?.jsonPrimitive
                ?.contentOrNull
                ?.takeIf { it.isNotBlank() }
                ?: email.substringBefore("@")

            val phone = profile["phone"]
                ?.jsonPrimitive
                ?.contentOrNull
                ?: ""

            val birthday = profile["birthday"]
                ?.jsonPrimitive
                ?.contentOrNull
                ?: ""

            val points = profile["points"]
                ?.jsonPrimitive
                ?.intOrNull
                ?: 0

            val stamps = profile["stamps"]
                ?.jsonPrimitive
                ?.intOrNull
                ?: 0

            // Each user has a separate Room database
            val targetName = "hakum-user-${user.id}.db"

            val targetRepo =
                customerRepositories.getOrPut(targetName) {
                    CustomerRepository(
                        openDatabase(targetName)
                    )
                }

            targetRepo.activateCloudCustomer(
                name = fullName,
                email = user.email ?: email.trim(),
                phone = phone,
                birthday = birthday,
                points = points,
                stamps = stamps
            )

            preferences.session(false)
            activeCloudUserId = user.id
            activeRepository.value = targetRepo
            preferences.session(true)
        }
    }

    // SUPABASE REGISTRATION
    fun registerCloud(
        name: String,
        email: String,
        phone: String,
        password: String,
        birthday: String
    ) {
        action {
            require(name.trim().length >= 2) {
                "Enter your full name."
            }

            require(email.contains("@")) {
                "Enter a valid email address."
            }

            require(phone.count { it.isDigit() } >= 10) {
                "Enter a valid phone number."
            }

            require(password.length >= 8) {
                "Password must have at least 8 characters."
            }

            if (birthday.isNotBlank()) {
                require(
                    !LocalDate.parse(birthday)
                        .isAfter(repository.today())
                ) {
                    "Birthday must be in the past."
                }
            }

            SupabaseClient.client.auth.signUpWith(Email) {
                this.email = email.trim()
                this.password = password

                data = buildJsonObject {
                    put("full_name", name.trim())
                    put("phone", phone.trim())

                    if (birthday.isNotBlank()) {
                        put("birthday", birthday)
                    }
                }
            }

            notices.send(
                "Registration submitted! Sign in after confirmation, if required."
            )
        }
    }

    // NEW: SAVE PROFILE TO SUPABASE AND ROOM
    fun saveProfile(
        name: String,
        phone: String,
        birthday: String
    ) {
        action("Profile saved successfully!") {

            val cleanName = name.trim()
            val cleanPhone = phone.trim()
            val cleanBirthday = birthday.trim()

            require(
                cleanName.length >= 2 &&
                        cleanPhone.count { it.isDigit() } >= 10
            ) {
                "Enter a name and valid phone number."
            }

            val currentCustomer = repository.snapshot().customer

            require(
                currentCustomer.birthday.isBlank() ||
                        currentCustomer.birthday == cleanBirthday
            ) {
                "Birthday is locked after the first save."
            }

            if (cleanBirthday.isNotBlank()) {
                require(
                    !LocalDate.parse(cleanBirthday)
                        .isAfter(repository.today())
                ) {
                    "Birthday must be in the past."
                }
            }

            val cloudUserId = activeCloudUserId

            if (cloudUserId != null) {

                val supabase = SupabaseClient.client

                val currentUser = requireNotNull(
                    supabase.auth.currentUserOrNull()
                ) {
                    "Your session has expired. Sign in again."
                }

                require(currentUser.id == cloudUserId) {
                    "Account mismatch. Sign in again."
                }

                // Update only editable customer information.
                // Points and stamps are never modified here.
                val result = supabase.from("profiles")
                    .update(
                        {
                            set("full_name", cleanName)
                            set("phone", cleanPhone)

                            if (cleanBirthday.isNotBlank()) {
                                set("birthday", cleanBirthday)
                            }
                        }
                    ) {
                        select()

                        filter {
                            eq("id", cloudUserId)
                        }
                    }
                    .decodeSingle<JsonObject>()

                require(result["id"] != null) {
                    "The profile was not updated."
                }
            }

            // Update Room only after successful cloud update.
            // Offline demo users update Room directly.
            repository.updateProfile(
                cleanName,
                cleanPhone,
                cleanBirthday
            )
        }
    }

    // OFFLINE DEMO
    fun demoLogin() {
        action {
            try {
                SupabaseClient.client.auth.signOut()
            } catch (_: Exception) {
                // Offline demo remains accessible
            }

            preferences.session(false)

            demoRepository.demoLogin()

            activeCloudUserId = null
            activeRepository.value = demoRepository

            preferences.session(true)
        }
    }

    // SUPABASE LOGOUT
    fun logout() {
        action("Signed out successfully!") {
            try {
                SupabaseClient.client.auth.signOut()
            } finally {
                preferences.session(false)
                activeCloudUserId = null
                activeRepository.value = demoRepository
            }
        }
    }

    override fun onCleared() {
        openedDatabases.forEach {
            it.close()
        }
        super.onCleared()
    }
}
