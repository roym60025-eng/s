package com.example.messaging

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayCircleFilled
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.VideoCall
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

enum class LinkPlatform(
    val displayName: String,
    val shortBadge: String,
    val accentHex: Long
) {
    YOUTUBE("YouTube", "YT", 0xFFFF0000L),
    INSTAGRAM("Instagram", "IG", 0xFFE1306CL),
    FACEBOOK("Facebook", "FB", 0xFF1877F2L),
    WHATSAPP("WhatsApp", "WA", 0xFF25D366L),
    TWITTER_X("X (Twitter)", "X", 0xFF14171AL),
    TIKTOK("TikTok", "TT", 0xFFFE2C55L),
    TELEGRAM("Telegram", "TG", 0xFF229ED9L),
    SPOTIFY("Spotify", "SP", 0xFF1DB954L),
    GITHUB("GitHub", "GH", 0xFF24292FL),
    LINKEDIN("LinkedIn", "IN", 0xFF0A66C2L),
    GOOGLE_MAPS("Google Maps", "MAP", 0xFF34A853L),
    GOOGLE_MEET("Google Meet", "MEET", 0xFF00897BL),
    GOOGLE_DRIVE("Google Drive", "DRV", 0xFF1A73E8L),
    GOOGLE_DOCS("Google Docs", "DOC", 0xFF4285F4L),
    GOOGLE_PHOTOS("Google Photos", "PHO", 0xFFEA4335L),
    GOOGLE_PLAY("Google Play", "PLAY", 0xFF01875FL),
    AMAZON("Amazon", "AMZ", 0xFFFF9900L),
    FLIPKART("Flipkart", "FK", 0xFF2874F0L),
    WEBSITE("Website", "WEB", 0xFF0284C7L)
}

data class DetectedLink(
    val rawText: String,
    val normalizedUrl: String,
    val host: String,
    val platform: LinkPlatform,
    val platformLabel: String,
    val startIndex: Int,
    val endIndex: Int
)

object LinkPreviewHelper {
    private val URL_REGEX = Regex(
        pattern = """((?:https?://|www\.)[^\s<>()]+|(?:youtu\.be|youtube\.com|m\.youtube\.com|instagram\.com|facebook\.com|fb\.watch|fb\.com|wa\.me|chat\.whatsapp\.com|x\.com|twitter\.com|tiktok\.com|vm\.tiktok\.com|t\.me|open\.spotify\.com|github\.com|linkedin\.com|maps\.app\.goo\.gl|meet\.google\.com|drive\.google\.com|docs\.google\.com|photos\.google\.com|play\.google\.com|amazon\.in|amazon\.com|amzn\.in|amzn\.to|flipkart\.com)/[^\s<>()]*)""",
        option = RegexOption.IGNORE_CASE
    )

    private val TRAILING_PUNCTUATION = setOf('.', ',', '!', '?', ';', ':', ')', ']', '}')

    fun extractLinks(text: String): List<DetectedLink> {
        if (text.isBlank()) return emptyList()
        return URL_REGEX.findAll(text).mapNotNull { match ->
            var raw = match.value
            var end = match.range.last + 1
            while (raw.isNotEmpty() && raw.last() in TRAILING_PUNCTUATION) {
                raw = raw.dropLast(1)
                end--
            }
            if (raw.isBlank()) return@mapNotNull null
            classifyUrl(raw, match.range.first, end)
        }.toList()
    }

    fun classifyUrl(
        rawUrl: String,
        startIndex: Int = 0,
        endIndex: Int = rawUrl.length
    ): DetectedLink {
        val trimmed = rawUrl.trim()
        val normalized = if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }

        val host = extractHost(normalized).lowercase(Locale.ROOT).removePrefix("www.")
        val platform = when {
            host == "youtu.be" || host.endsWith("youtube.com") || host.endsWith("youtube-nocookie.com") ->
                LinkPlatform.YOUTUBE
            host == "instagr.am" || host.endsWith("instagram.com") ->
                LinkPlatform.INSTAGRAM
            host == "fb.watch" || host == "fb.com" || host.endsWith("facebook.com") ->
                LinkPlatform.FACEBOOK
            host == "wa.me" || host.endsWith("whatsapp.com") ->
                LinkPlatform.WHATSAPP
            host == "x.com" || host.endsWith("twitter.com") || host == "t.co" ->
                LinkPlatform.TWITTER_X
            host.endsWith("tiktok.com") ->
                LinkPlatform.TIKTOK
            host == "t.me" || host.endsWith("telegram.me") || host.endsWith("telegram.org") ->
                LinkPlatform.TELEGRAM
            host.endsWith("spotify.com") ->
                LinkPlatform.SPOTIFY
            host.endsWith("github.com") ->
                LinkPlatform.GITHUB
            host.endsWith("linkedin.com") || host == "lnkd.in" ->
                LinkPlatform.LINKEDIN
            host == "maps.app.goo.gl" || host.startsWith("maps.google.") || normalized.contains("google.com/maps", ignoreCase = true) ->
                LinkPlatform.GOOGLE_MAPS
            host == "meet.google.com" ->
                LinkPlatform.GOOGLE_MEET
            host == "drive.google.com" ->
                LinkPlatform.GOOGLE_DRIVE
            host == "docs.google.com" ->
                LinkPlatform.GOOGLE_DOCS
            host == "photos.google.com" || host == "photos.app.goo.gl" ->
                LinkPlatform.GOOGLE_PHOTOS
            host == "play.google.com" ->
                LinkPlatform.GOOGLE_PLAY
            host.startsWith("amazon.") || host.startsWith("amzn.") ->
                LinkPlatform.AMAZON
            host.endsWith("flipkart.com") || host == "dl.flipkart.com" ->
                LinkPlatform.FLIPKART
            else -> LinkPlatform.WEBSITE
        }

        val label = if (platform == LinkPlatform.WEBSITE && host.isNotBlank()) {
            val core = host.split('.').firstOrNull { it.isNotBlank() && it != "m" } ?: host
            core.replaceFirstChar { it.uppercase(Locale.ROOT) }
        } else {
            platform.displayName
        }

        return DetectedLink(
            rawText = trimmed,
            normalizedUrl = normalized,
            host = host,
            platform = platform,
            platformLabel = label,
            startIndex = startIndex,
            endIndex = endIndex
        )
    }

    private fun extractHost(normalizedUrl: String): String {
        val afterScheme = normalizedUrl.substringAfter("://", normalizedUrl)
        val authority = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
        return authority.substringBefore(':').substringAfter('@')
    }

    fun openExternalLink(context: Context, normalizedUrl: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(normalizedUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure {
            Toast.makeText(context, "Unable to open link", Toast.LENGTH_SHORT).show()
        }
    }
}

private fun platformIcon(platform: LinkPlatform): ImageVector = when (platform) {
    LinkPlatform.YOUTUBE, LinkPlatform.TIKTOK -> Icons.Default.PlayCircleFilled
    LinkPlatform.INSTAGRAM, LinkPlatform.GOOGLE_PHOTOS -> Icons.Default.PhotoLibrary
    LinkPlatform.WHATSAPP, LinkPlatform.TELEGRAM -> Icons.Default.Chat
    LinkPlatform.SPOTIFY -> Icons.Default.MusicNote
    LinkPlatform.GITHUB -> Icons.Default.Code
    LinkPlatform.GOOGLE_MAPS -> Icons.Default.LocationOn
    LinkPlatform.GOOGLE_MEET -> Icons.Default.VideoCall
    LinkPlatform.GOOGLE_DRIVE -> Icons.Default.Folder
    LinkPlatform.GOOGLE_DOCS -> Icons.Default.Description
    LinkPlatform.AMAZON, LinkPlatform.FLIPKART, LinkPlatform.GOOGLE_PLAY -> Icons.Default.ShoppingBag
    LinkPlatform.FACEBOOK, LinkPlatform.TWITTER_X, LinkPlatform.LINKEDIN -> Icons.Default.Public
    LinkPlatform.WEBSITE -> Icons.Default.Language
}

@Composable
fun RichMessageTextWithLinkCard(
    text: String,
    textColor: Color,
    metaColor: Color,
    accentColor: Color,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val links = remember(text) { LinkPreviewHelper.extractLinks(text) }

    Column(modifier = modifier) {
        if (links.isEmpty()) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                color = textColor
            )
        } else {
            val linkColor = if (isDark) Color(0xFF53BDEB) else Color(0xFF027EB5)
            val annotated = remember(text, links, linkColor) {
                buildAnnotatedString {
                    var cursor = 0
                    links.forEach { link ->
                        if (link.startIndex > cursor) {
                            append(text.substring(cursor, link.startIndex))
                        }
                        withLink(
                            LinkAnnotation.Clickable(
                                tag = link.normalizedUrl,
                                styles = TextLinkStyles(
                                    style = SpanStyle(
                                        color = linkColor,
                                        textDecoration = TextDecoration.Underline,
                                        fontWeight = FontWeight.Medium
                                    )
                                ),
                                linkInteractionListener = {
                                    LinkPreviewHelper.openExternalLink(context, link.normalizedUrl)
                                }
                            )
                        ) {
                            append(text.substring(link.startIndex, link.endIndex))
                        }
                        cursor = link.endIndex
                    }
                    if (cursor < text.length) {
                        append(text.substring(cursor))
                    }
                }
            }

            Text(
                text = annotated,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                color = textColor
            )

            val primaryLink = links.first()
            val brandColor = Color(primaryLink.platform.accentHex)
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (isDark) Color.Black.copy(alpha = 0.28f) else Color.Black.copy(alpha = 0.055f),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        LinkPreviewHelper.openExternalLink(context, primaryLink.normalizedUrl)
                    }
                    .testTag("link_platform_card_${primaryLink.platform.name.lowercase()}")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .height(58.dp)
                            .background(brandColor)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(brandColor.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = platformIcon(primaryLink.platform),
                            contentDescription = primaryLink.platformLabel,
                            tint = brandColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = primaryLink.platformLabel,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = textColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = brandColor.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = primaryLink.platform.shortBadge,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                                    color = brandColor,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        }
                        Text(
                            text = primaryLink.host.ifBlank { primaryLink.normalizedUrl },
                            style = MaterialTheme.typography.bodySmall,
                            color = metaColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Tap to open on ${primaryLink.platformLabel}",
                            style = MaterialTheme.typography.labelSmall,
                            color = accentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = "Open ${primaryLink.platformLabel}",
                        tint = metaColor,
                        modifier = Modifier.padding(end = 10.dp).size(18.dp)
                    )
                }
            }
        }
    }
}
