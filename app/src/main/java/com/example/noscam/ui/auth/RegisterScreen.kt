package com.example.noscam.ui.auth

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.example.noscam.data.model.Role
import com.example.noscam.ui.components.BigButton
import com.example.noscam.ui.components.BigTextField

@Composable
fun RegisterScreen(viewModel: AuthViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var role by rememberSaveable { mutableStateOf(Role.GRANDMA) }
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var inviteCode by rememberSaveable { mutableStateOf("") }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
    ) {
        Text(
            text = stringResource(R.string.register_title),
            fontSize = 32.sp,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(20.dp))
        Text(stringResource(R.string.register_role_question), fontSize = 22.sp)
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            RoleOption(
                text = stringResource(R.string.role_grandma),
                selected = role == Role.GRANDMA,
                onClick = { role = Role.GRANDMA },
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(12.dp))
            RoleOption(
                text = stringResource(R.string.role_granddaughter),
                selected = role == Role.GRANDDAUGHTER,
                onClick = { role = Role.GRANDDAUGHTER },
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(20.dp))

        BigTextField(name, { name = it }, stringResource(R.string.field_name))
        Spacer(Modifier.height(12.dp))
        BigTextField(email, { email = it }, stringResource(R.string.field_email), keyboardType = KeyboardType.Email)
        Spacer(Modifier.height(12.dp))
        BigTextField(password, { password = it }, stringResource(R.string.field_password), isPassword = true)

        if (role == Role.GRANDDAUGHTER) {
            Spacer(Modifier.height(12.dp))
            BigTextField(inviteCode, { inviteCode = it }, stringResource(R.string.field_invite_code))
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.register_invite_hint), fontSize = 18.sp)
        }
        Spacer(Modifier.height(16.dp))

        state.errorRes?.let {
            Text(stringResource(it), color = MaterialTheme.colorScheme.error, fontSize = 18.sp)
            Spacer(Modifier.height(16.dp))
        }

        if (state.isLoading) {
            CircularProgressIndicator()
        } else {
            BigButton(stringResource(R.string.action_register_submit), {
                viewModel.register(role, name, "", email, password, inviteCode)
            })
            Spacer(Modifier.height(16.dp))
            BigButton(stringResource(R.string.action_back), {
                viewModel.clearError()
                onBack()
            }, secondary = true)
        }
    }
}

@Composable
private fun RoleOption(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val m = modifier.heightIn(min = 72.dp)
    if (selected) {
        Button(onClick = onClick, modifier = m) { Text(text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold) }
    } else {
        OutlinedButton(onClick = onClick, modifier = m) { Text(text, fontSize = 18.sp) }
    }
}
