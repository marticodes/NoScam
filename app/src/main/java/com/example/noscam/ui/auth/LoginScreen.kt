package com.example.noscam.ui.auth

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.noscam.R
import com.example.noscam.ui.components.BigButton
import com.example.noscam.ui.components.BigTextField

@Composable
fun LoginScreen(viewModel: AuthViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
    ) {
        Text(
            text = stringResource(R.string.login_title),
            fontSize = 32.sp,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Enter account credentials to log in to this phone.",
            fontSize = 16.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))

        BigTextField(
            value = email,
            onValueChange = { email = it },
            label = stringResource(R.string.field_email),
            keyboardType = KeyboardType.Email
        )
        Spacer(Modifier.height(16.dp))
        BigTextField(
            value = password,
            onValueChange = { password = it },
            label = stringResource(R.string.field_password),
            isPassword = true
        )
        Spacer(Modifier.height(16.dp))

        state.errorRes?.let {
            Text(stringResource(it), color = MaterialTheme.colorScheme.error, fontSize = 18.sp)
            Spacer(Modifier.height(16.dp))
        }

        if (state.isLoading) {
            CircularProgressIndicator()
        } else {
            BigButton(stringResource(R.string.action_login), { viewModel.login(email, password) })
            Spacer(Modifier.height(16.dp))
            BigButton(stringResource(R.string.action_back), {
                viewModel.clearError()
                onBack()
            }, secondary = true)
        }
    }
}
