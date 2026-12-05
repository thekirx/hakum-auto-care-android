package com.hakum.customer.ui.auth

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp

import com.hakum.customer.CustomerViewModel
import com.hakum.customer.ui.components.*

@Composable
fun AuthScreen(vm: CustomerViewModel) {

    var signup by rememberSaveable { mutableStateOf(false) }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var birthday by rememberSaveable { mutableStateOf("") }

    Page {
        Spacer(Modifier.height(28.dp))

        Eyebrow("Hakum Auto Care")

        Heading(
            if (signup) "Join the club."
            else "Care for your car.\nRewards for you.",
            "Your garage, visits and rewards, in one place."
        )

        Panel {
            Text(
                if (signup) "Create an account" else "Welcome back",
                style = MaterialTheme.typography.titleLarge
            )

            // Registration fields
            if (signup) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Full name") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Phone") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                OutlinedTextField(
                    value = birthday,
                    onValueChange = { birthday = it },
                    label = {
                        Text("Birthday · YYYY-MM-DD (optional)")
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
            }

            // Email
            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text("Email") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            // Password
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("Password") },
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            // Supabase login and registration
            Primary(
                if (signup) "Create account" else "Sign in",
                email.isNotBlank() && password.isNotBlank()
            ) {
                if (signup) {
                    vm.registerCloud(
                        name = name,
                        email = email,
                        phone = phone,
                        password = password,
                        birthday = birthday
                    )
                } else {
                    vm.login(email, password)
                }
            }

            // Switch between login and registration
            TextButton(
                onClick = { signup = !signup }
            ) {
                Text(
                    if (signup) "Already a member? Sign in"
                    else "New here? Create an account"
                )
            }
        }

        // Offline demo
        Primary("Explore demo account") {
            vm.demoLogin()
        }

        Muted(
            "OFFLINE DEMO · Fictional data only.\n" +
                    "Demo: alex@example.test / hakumdemo\n" +
                    "The demo button restores Alex if another local account is active."
        )
    }
}
