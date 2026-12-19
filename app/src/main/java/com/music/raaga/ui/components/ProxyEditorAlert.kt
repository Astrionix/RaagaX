package com.music.raaga.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.music.raaga.data.proxy.ProxyConfig
import com.music.raaga.data.proxy.ProxyMode
import com.music.raaga.data.proxy.ProxyProtocol
import com.music.raaga.data.proxy.ProxyTester
import com.music.raaga.data.proxy.ProxyValidationError
import com.music.raaga.data.proxy.SourceProxy
import com.music.raaga.data.settings.AppSettings
import com.music.raaga.data.sources.SourceConfig
import com.music.raaga.data.sources.SourceKind
import com.music.raaga.data.sources.SourceRegistry
import com.music.raaga.data.sources.addon.AddonClient
import kotlinx.coroutines.launch

@Composable
fun GlobalProxyEditorAlert(
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val saved = remember { AppSettings.proxyConfig }
    var enabled by remember { mutableStateOf(saved.enabled) }
    var protocol by remember { mutableStateOf(saved.protocol) }
    var host by remember { mutableStateOf(saved.host) }
    var port by remember { mutableStateOf(if (saved.port > 0) saved.port.toString() else "") }
    var username by remember { mutableStateOf(saved.username) }
    var password by remember { mutableStateOf(saved.password) }
    var testing by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    val draft = ProxyConfig(
        enabled = enabled,
        protocol = protocol,
        host = host,
        port = port.toIntOrNull() ?: 0,
        username = username,
        password = password,
    ).normalized()
    val error = draft.validationError()

    Dialog(onDismissRequest = { if (!testing) onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            modifier = Modifier
                .width(320.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.surface)
                .padding(bottom = 4.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            ) {
                Text("Network Proxy", fontSize = 17.sp, fontWeight = FontWeight.W600, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                Text(
                    "Route HTTP/SOCKS5 traffic through a custom proxy (fail-closed).",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp),
                    textAlign = TextAlign.Center,
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Enable proxy", fontSize = 14.sp)
                    Switch(checked = enabled, onCheckedChange = { enabled = it; status = null })
                }
                Spacer(Modifier.height(8.dp))
                ProtocolRow(protocol = protocol, onSelect = { protocol = it; status = null })
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = host, onValueChange = { host = it; status = null }, label = { Text("Host") }, singleLine = true, enabled = !testing, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(value = port, onValueChange = { port = it.filter(Char::isDigit); status = null }, label = { Text("Port") }, singleLine = true, enabled = !testing, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(value = username, onValueChange = { username = it; status = null }, label = { Text("Username (optional)") }, singleLine = true, enabled = !testing, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(value = password, onValueChange = { password = it; status = null }, label = { Text("Password (optional)") }, singleLine = true, enabled = !testing, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                error?.let {
                    Text(validationMessage(it), fontSize = 12.sp, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 6.dp))
                }
                status?.let { (msg, good) ->
                    Text(msg, fontSize = 12.sp, color = if (good) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 6.dp))
                }
            }
            AlertRule()
            AlertAction(label = if (testing) "Testing..." else "Test", emphasised = false, enabled = !testing && error == null && enabled, onClick = {
                testing = true; status = null
                scope.launch {
                    val res = ProxyTester.test(draft)
                    testing = false
                    status = if (res.isSuccess) "Proxy reachable" to true else (res.exceptionOrNull()?.message ?: "Proxy test failed") to false
                }
            })
            AlertRule()
            AlertAction(label = "Save", emphasised = true, enabled = !testing && error == null, onClick = {
                AppSettings.setProxyConfig(draft)
                onDismiss()
            })
            AlertRule()
            AlertAction(label = "Cancel", emphasised = false, enabled = !testing, onClick = onDismiss)
        }
    }
}

@Composable
fun SourceProxyEditorAlert(
    config: SourceConfig,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var mode by remember(config.id) { mutableStateOf(config.proxy.mode) }
    var protocol by remember(config.id) { mutableStateOf(config.proxy.protocol) }
    var host by remember(config.id) { mutableStateOf(config.proxy.host) }
    var port by remember(config.id) { mutableStateOf(if (config.proxy.port > 0) config.proxy.port.toString() else "") }
    var username by remember(config.id) { mutableStateOf(config.proxy.username) }
    var password by remember(config.id) { mutableStateOf(config.proxy.password) }
    var testing by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    val sourceProxy = SourceProxy(mode, protocol, host, port.toIntOrNull() ?: 0, username, password).normalized()
    val error = sourceProxy.validationError()

    Dialog(onDismissRequest = { if (!testing) onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            modifier = Modifier
                .width(320.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.surface)
                .padding(bottom = 4.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            ) {
                Text("Source Proxy", fontSize = 17.sp, fontWeight = FontWeight.W600, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                Text(config.displayName, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 10.dp), textAlign = TextAlign.Center)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ProxyMode.entries.forEach { m ->
                        val selected = mode == m
                        Text(
                            text = m.name.lowercase().replaceFirstChar(Char::uppercase),
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.W600 else FontWeight.W400,
                            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { mode = m; status = null }
                                .padding(vertical = 7.dp),
                        )
                    }
                }
                if (mode == ProxyMode.CUSTOM) {
                    Spacer(Modifier.height(10.dp))
                    ProtocolRow(protocol = protocol, onSelect = { protocol = it; status = null })
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(value = host, onValueChange = { host = it; status = null }, label = { Text("Host") }, singleLine = true, enabled = !testing, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(value = port, onValueChange = { port = it.filter(Char::isDigit); status = null }, label = { Text("Port") }, singleLine = true, enabled = !testing, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(value = username, onValueChange = { username = it; status = null }, label = { Text("Username (optional)") }, singleLine = true, enabled = !testing, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(value = password, onValueChange = { password = it; status = null }, label = { Text("Password (optional)") }, singleLine = true, enabled = !testing, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                }
                error?.let { Text(validationMessage(it), fontSize = 12.sp, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 6.dp)) }
                status?.let { (msg, good) -> Text(msg, fontSize = 12.sp, color = if (good) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 6.dp)) }
            }
            AlertRule()
            AlertAction(label = if (testing) "Testing..." else "Test", emphasised = false, enabled = !testing && error == null, onClick = {
                testing = true; status = null
                val target = if (config.baseUrl.isBlank()) ProxyTester.DEFAULT_TEST_URL
                else if (config.kind == SourceKind.ADDON) AddonClient.manifestUrl(AddonClient.normalizeBase(config.baseUrl))
                else config.baseUrl
                scope.launch {
                    val res = when (mode) {
                        ProxyMode.INHERIT -> ProxyTester.test(AppSettings.proxyConfig.takeIf { it.enabled }, target)
                        ProxyMode.DIRECT -> ProxyTester.test(null, target)
                        ProxyMode.CUSTOM -> ProxyTester.test(sourceProxy.customConfig(), target)
                    }
                    testing = false
                    status = if (res.isSuccess) "Reachable" to true else (res.exceptionOrNull()?.message ?: "Failed") to false
                }
            })
            AlertRule()
            AlertAction(label = "Save", emphasised = true, enabled = !testing && error == null, onClick = {
                SourceRegistry.config(config.id)?.let { latest ->
                    SourceRegistry.update(latest.copy(proxy = sourceProxy))
                }
                onDismiss()
            })
            AlertRule()
            AlertAction(label = "Cancel", emphasised = false, enabled = !testing, onClick = onDismiss)
        }
    }
}

@Composable
private fun ProtocolRow(protocol: ProxyProtocol, onSelect: (ProxyProtocol) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ProxyProtocol.entries.forEach { p ->
            val selected = protocol == p
            Text(
                text = p.name,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.W600 else FontWeight.W400,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                    .clickable { onSelect(p) }
                    .padding(vertical = 7.dp),
            )
        }
    }
}

private fun validationMessage(error: ProxyValidationError): String = when (error) {
    ProxyValidationError.HOST_REQUIRED -> "Proxy host is required"
    ProxyValidationError.HOST_INVALID -> "Enter a valid hostname or IP address"
    ProxyValidationError.PORT_REQUIRED -> "Proxy port is required"
    ProxyValidationError.PORT_INVALID -> "Port must be between 1 and 65535"
}
