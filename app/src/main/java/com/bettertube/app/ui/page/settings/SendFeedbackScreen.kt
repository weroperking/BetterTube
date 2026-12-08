package com.bettertube.app.ui.page.settings

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.bettertube.app.R
import com.bettertube.app.ui.components.PrimaryButton
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.ui.theme.betterTubeColors
import com.bettertube.app.util.UpdateUtil

private const val MAX_FEEDBACK_CHARS = 1000
private const val MAX_MEDIA_ATTACHMENTS = 9

@Composable
fun SendFeedbackScreen(
    ytDlpVersion: String,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var details by rememberSaveable { mutableStateOf("") }
    var contactDetails by rememberSaveable { mutableStateOf("") }
    val attachments = remember { mutableStateListOf<Uri>() }

    val pickMultipleLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.PickMultipleVisualMedia(MAX_MEDIA_ATTACHMENTS)
        ) { uris ->
            uris.forEach { uri ->
                if (attachments.size < MAX_MEDIA_ATTACHMENTS && uri !in attachments) {
                    attachments.add(uri)
                }
            }
        }

    val pickSingleLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.PickVisualMedia()
        ) { uri ->
            if (uri != null && attachments.size < MAX_MEDIA_ATTACHMENTS && uri !in attachments) {
                attachments.add(uri)
            }
        }

    fun launchMediaPicker() {
        val remaining = MAX_MEDIA_ATTACHMENTS - attachments.size
        if (remaining <= 0) return
        val request = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
        if (remaining == 1) {
            pickSingleLauncher.launch(request)
        } else {
            pickMultipleLauncher.launch(request)
        }
    }

    fun dispatchFeedback(preferEmail: Boolean) {
        sendFeedbackIntent(
            context = context,
            details = details.trim(),
            contactDetails = contactDetails.trim(),
            attachments = attachments.toList(),
            ytDlpVersion = ytDlpVersion,
            preferEmail = preferEmail,
        )
    }

    Column(modifier = modifier.fillMaxSize().imePadding()) {
        SettingsTopBar(
            title = stringResource(R.string.send_feedback_title),
            onNavigateBack = onNavigateBack,
            backTestTag = "feedback_back_button",
            trailingContent = {
                IconButton(
                    onClick = { dispatchFeedback(preferEmail = true) },
                    modifier = Modifier.size(48.dp).testTag("feedback_top_mail_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Email,
                        contentDescription = stringResource(R.string.feedback_mail_cd),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            },
        )

        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            Text(
                text =
                    buildAnnotatedString {
                        append(stringResource(R.string.feedback_details_label))
                        append(" ")
                        withStyle(SpanStyle(color = MaterialTheme.colorScheme.error)) {
                            append("*")
                        }
                    },
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(10.dp))

            val fieldColors =
                OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    focusedBorderColor = MaterialTheme.colorScheme.outline,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    cursorColor = MaterialTheme.betterTubeColors.accent,
                )

            OutlinedTextField(
                value = details,
                onValueChange = { updated ->
                    if (updated.length <= MAX_FEEDBACK_CHARS) {
                        details = updated
                    }
                },
                placeholder = {
                    Text(
                        text = stringResource(R.string.feedback_details_hint),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                colors = fieldColors,
                shape = MaterialTheme.shapes.medium,
                minLines = 5,
                maxLines = 9,
                modifier =
                    Modifier.fillMaxWidth()
                        .heightIn(min = 148.dp)
                        .testTag("feedback_details_input"),
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                Text(
                    text = stringResource(R.string.feedback_char_counter, details.length),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("feedback_char_counter"),
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = stringResource(R.string.feedback_contact_label),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = contactDetails,
                onValueChange = { contactDetails = it },
                placeholder = {
                    Text(
                        text = stringResource(R.string.feedback_contact_hint),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                colors = fieldColors,
                shape = MaterialTheme.shapes.medium,
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("feedback_contact_input"),
            )

            Spacer(modifier = Modifier.height(22.dp))

            Text(
                text = stringResource(R.string.feedback_media_label, attachments.size),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                attachments.forEachIndexed { index, uri ->
                    Box(
                        modifier =
                            Modifier.size(80.dp)
                                .clip(MaterialTheme.shapes.medium)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .testTag("feedback_attachment_$index")
                    ) {
                        AsyncImage(
                            model = uri,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(
                            modifier =
                                Modifier.align(Alignment.TopEnd)
                                    .padding(4.dp)
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.betterTubeColors.badgeOverlay)
                                    .clickable(role = Role.Button) { attachments.remove(uri) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = stringResource(R.string.feedback_remove_media_cd),
                                tint = MaterialTheme.betterTubeColors.badgeContent,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }

                if (attachments.size < MAX_MEDIA_ATTACHMENTS) {
                    Surface(
                        onClick = ::launchMediaPicker,
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.size(80.dp).testTag("feedback_add_media_button"),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.AddPhotoAlternate,
                                contentDescription = stringResource(R.string.feedback_add_media_cd),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = stringResource(R.string.feedback_or_github),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.betterTubeColors.link,
                textDecoration = TextDecoration.Underline,
                modifier =
                    Modifier.clip(RoundedCornerShape(6.dp))
                        .clickable(role = Role.Button) { dispatchFeedback(preferEmail = false) }
                        .padding(vertical = 8.dp)
                        .testTag("feedback_github_link"),
            )
        }

        Box(
            modifier =
                Modifier.fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            PrimaryButton(
                text = stringResource(R.string.feedback_send),
                enabled = details.isNotBlank(),
                onClick = { dispatchFeedback(preferEmail = true) },
                testTag = "feedback_send_button",
            )
        }
    }
}

private fun sendFeedbackIntent(
    context: Context,
    details: String,
    contactDetails: String,
    attachments: List<Uri>,
    ytDlpVersion: String,
    preferEmail: Boolean,
) {
    val pkgInfo =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(0),
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
        }
    val versionName = pkgInfo.versionName ?: "1.2.3"
    val versionCode =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pkgInfo.longVersionCode
        else @Suppress("DEPRECATION") pkgInfo.versionCode.toLong()
    val androidRelease = Build.VERSION.RELEASE ?: Build.VERSION.SDK_INT.toString()
    val deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
    val resolvedYtDlp = ytDlpVersion.ifBlank { context.getString(R.string.unknown) }

    val subject = context.getString(R.string.feedback_email_subject, versionName)
    val body =
        buildString {
            if (details.isNotBlank()) {
                append(details)
                append("\n\n")
            }
            if (contactDetails.isNotBlank()) {
                append("Contact: ")
                append(contactDetails)
                append("\n\n")
            }
            append("--- Diagnostics ---\n")
            append("App version: $versionName ($versionCode)\n")
            append("Android version: Android $androidRelease (API ${Build.VERSION.SDK_INT})\n")
            append("Device model: $deviceModel\n")
            append("yt-dlp version: $resolvedYtDlp\n")
        }

    if (preferEmail) {
        val emailIntent =
            when {
                attachments.size > 1 ->
                    Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                        type = "*/*"
                        putExtra(Intent.EXTRA_EMAIL, arrayOf(UpdateUtil.FEEDBACK_EMAIL))
                        putExtra(Intent.EXTRA_SUBJECT, subject)
                        putExtra(Intent.EXTRA_TEXT, body)
                        putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(attachments))
                        val clip = ClipData.newUri(context.contentResolver, "attachment", attachments.first())
                        for (i in 1 until attachments.size) {
                            clip.addItem(ClipData.Item(attachments[i]))
                        }
                        clipData = clip
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }

                attachments.size == 1 ->
                    Intent(Intent.ACTION_SEND).apply {
                        type = "*/*"
                        putExtra(Intent.EXTRA_EMAIL, arrayOf(UpdateUtil.FEEDBACK_EMAIL))
                        putExtra(Intent.EXTRA_SUBJECT, subject)
                        putExtra(Intent.EXTRA_TEXT, body)
                        putExtra(Intent.EXTRA_STREAM, attachments.first())
                        clipData = ClipData.newUri(context.contentResolver, "attachment", attachments.first())
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }

                else ->
                    Intent(Intent.ACTION_SENDTO).apply {
                        data = Uri.parse("mailto:${UpdateUtil.FEEDBACK_EMAIL}")
                        putExtra(Intent.EXTRA_SUBJECT, subject)
                        putExtra(Intent.EXTRA_TEXT, body)
                    }
            }

        val emailLaunched =
            runCatching {
                    context.startActivity(
                        Intent.createChooser(
                            emailIntent,
                            context.getString(R.string.feedback_chooser_title),
                        )
                    )
                }
                .isSuccess
        if (emailLaunched) return
    }

    val githubUri =
        Uri.parse(UpdateUtil.PROJECT_ISSUES_URL)
            .buildUpon()
            .appendQueryParameter("title", subject)
            .appendQueryParameter("body", body)
            .build()
    val githubIntent = Intent(Intent.ACTION_VIEW, githubUri)
    val githubLaunched = runCatching { context.startActivity(githubIntent) }.isSuccess
    if (githubLaunched) {
        if (preferEmail) {
            Toast.makeText(context, R.string.feedback_opened_github, Toast.LENGTH_SHORT).show()
        }
    } else {
        Toast.makeText(context, R.string.feedback_open_failed, Toast.LENGTH_SHORT).show()
    }
}

@Preview(showBackground = true)
@Composable
private fun SendFeedbackScreenPreview() {
    BetterTubeTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.background) {
            SendFeedbackScreen(ytDlpVersion = "2026.01.01", onNavigateBack = {})
        }
    }
}
