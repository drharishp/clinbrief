package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.ClinicProfile
import com.example.ui.UiState
import com.example.ui.components.LetterheadPreviewCard

@Composable
fun ClinicProfileTabScreen(
    profileState: UiState<ClinicProfile>,
    logoRevision: Int,
    accountEmail: String,
    onSaveProfile: (ClinicProfile) -> Unit,
    onPickCustomLogo: (Uri) -> Unit,
    onResetLogo: () -> Unit,
    onSignOut: () -> Unit
) {
    when (profileState) {
        is UiState.Loading -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        is UiState.Error -> {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(profileState.message, color = MaterialTheme.colorScheme.error)
            }
        }
        is UiState.Success -> {
            val loaded = profileState.data

            var clinicWordMark by remember { mutableStateOf(loaded.clinicWordMark) }
            var tagline by remember { mutableStateOf(loaded.tagline) }
            var clinicianName by remember { mutableStateOf(loaded.clinicianName) }
            var credentials by remember { mutableStateOf(loaded.credentials) }
            var licenseNumber by remember { mutableStateOf(loaded.licenseNumber) }
            var phone by remember { mutableStateOf(loaded.phone) }
            var email by remember { mutableStateOf(loaded.email) }
            var website by remember { mutableStateOf(loaded.website) }
            var address by remember { mutableStateOf(loaded.address) }
            var footerDisclaimer by remember { mutableStateOf(loaded.footerDisclaimer) }
            var currencySymbol by remember { mutableStateOf(loaded.currencySymbol.ifBlank { "$" }) }

            LaunchedEffect(loaded.updatedAt, loaded.clinicWordMark) {
                clinicWordMark = loaded.clinicWordMark
                tagline = loaded.tagline
                clinicianName = loaded.clinicianName
                credentials = loaded.credentials
                licenseNumber = loaded.licenseNumber
                phone = loaded.phone
                email = loaded.email
                website = loaded.website
                address = loaded.address
                footerDisclaimer = loaded.footerDisclaimer
                currencySymbol = loaded.currencySymbol.ifBlank { "$" }
            }

            val draftProfile = loaded.copy(
                clinicWordMark = clinicWordMark,
                tagline = tagline,
                clinicianName = clinicianName,
                credentials = credentials,
                licenseNumber = licenseNumber,
                phone = phone,
                email = email,
                website = website,
                address = address,
                footerDisclaimer = footerDisclaimer,
                currencySymbol = currencySymbol
            )

            val logoPicker = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.PickVisualMedia()
            ) { uri ->
                if (uri != null) onPickCustomLogo(uri)
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Live Letterhead Printout Preview
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "LIVE PRINTOUT LETTERHEAD PREVIEW",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LetterheadPreviewCard(
                        profile = draftProfile,
                        logoRevision = logoRevision
                    )
                }

                // Logo Upload Controls
                FormSectionCard(title = "Clinic Logo & Word-Mark") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                logoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier.weight(1f).testTag("clinic_upload_logo_button")
                        ) {
                            Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Upload Logo")
                        }
                        OutlinedButton(
                            onClick = onResetLogo,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier.testTag("clinic_reset_logo_button")
                        ) {
                            Icon(Icons.Filled.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Default")
                        }
                    }

                    OutlinedTextField(
                        value = clinicWordMark,
                        onValueChange = { clinicWordMark = it },
                        label = { Text("Clinic Word-Mark *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("clinic_wordmark_input")
                    )
                    OutlinedTextField(
                        value = tagline,
                        onValueChange = { tagline = it },
                        label = { Text("Specialty Tagline") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Clinician Credentials & Contact Details
                FormSectionCard(title = "Clinician & Contact Details") {
                    OutlinedTextField(
                        value = clinicianName,
                        onValueChange = { clinicianName = it },
                        label = { Text("Clinician Full Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("clinic_clinician_name_input")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = credentials,
                            onValueChange = { credentials = it },
                            label = { Text("Credentials") },
                            placeholder = { Text("MD, PhD, LPC") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = licenseNumber,
                            onValueChange = { licenseNumber = it },
                            label = { Text("License / Reg #") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = phone,
                            onValueChange = { phone = it },
                            label = { Text("Phone") },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("clinic_phone_input")
                        )
                        OutlinedTextField(
                            value = email,
                            onValueChange = { email = it },
                            label = { Text("Contact Email") },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("clinic_email_input")
                        )
                    }
                    OutlinedTextField(
                        value = website,
                        onValueChange = { website = it },
                        label = { Text("Website") },
                        placeholder = { Text("https://psyzen.care") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = address,
                        onValueChange = { address = it },
                        label = { Text("Clinic Address") },
                        minLines = 2,
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Billing Currency & Confidentiality Footer
                FormSectionCard(title = "Printout & Billing Defaults") {
                    Text(
                        text = "Default Invoice Currency",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf("$", "₹", "£", "€", "A$", "C$")) { sym ->
                            FilterChip(
                                selected = currencySymbol == sym,
                                onClick = { currencySymbol = sym },
                                label = { Text(sym) }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = footerDisclaimer,
                        onValueChange = { footerDisclaimer = it },
                        label = { Text("Confidentiality Footer Notice") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Button(
                        onClick = { onSaveProfile(draftProfile) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("clinic_save_profile_button")
                    ) {
                        Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Save Branding & Contact Details")
                    }
                }

                // Account & Sign-Out
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Signed-in Account",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = accountEmail.ifBlank { "Google Account" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedButton(
                            onClick = onSignOut,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("sign_out_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.action_sign_out))
                        }
                    }
                }
            }
        }
    }
}
