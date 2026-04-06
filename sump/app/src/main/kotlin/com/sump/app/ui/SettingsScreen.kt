package com.sump.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun SettingsScreen() {
    var samplingIntervalMs by remember { mutableStateOf("50") }
    var enableCpu by remember { mutableStateOf(true) }
    var enableMemory by remember { mutableStateOf(true) }
    var enableGpu by remember { mutableStateOf(true) }
    var enableThermal by remember { mutableStateOf(true) }
    var enablePower by remember { mutableStateOf(true) }
    var adbPort by remember { mutableStateOf("7700") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            "Settings",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Telemetry Agent", style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = samplingIntervalMs,
                    onValueChange = { samplingIntervalMs = it },
                    label = { Text("Sampling Interval (ms)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = adbPort,
                    onValueChange = { adbPort = it },
                    label = { Text("ADB Forward Port") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Samplers", style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(8.dp))

                SamplerToggle("CPU Sampler", enableCpu) { enableCpu = it }
                SamplerToggle("Memory Sampler", enableMemory) { enableMemory = it }
                SamplerToggle("GPU Sampler", enableGpu) { enableGpu = it }
                SamplerToggle("Thermal Sampler", enableThermal) { enableThermal = it }
                SamplerToggle("Power Sampler", enablePower) { enablePower = it }
            }
        }
    }
}

@Composable
private fun SamplerToggle(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
