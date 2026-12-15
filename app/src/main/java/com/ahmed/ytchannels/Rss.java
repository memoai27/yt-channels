package com.ahmed.ytchannels;

import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads YouTube's public feeds and channel pages. No API key, no account, no server:
 * the channel RSS feed is parsed on the device and a handle is turned into a channel
 * id by reading the channel page's HTML.
 */
public final class Rss {

    public static final class Video {
        public final String videoId;
        public final String title;
        public final String channelName;
        public final String channelId;
        public final long published;

        public Video(String videoId, String title, String channelName, String channelId, long published) {
            this.videoId = videoId;
            this.title = title == null ? "" : title;
            this.channelName = channelName == null ? "" : channelName;
            this.channelId = channelId == null ? "" : channelId;
            this.published = published;
        }
    }

    private static final String UA =
            "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) "
                    + "Chrome/120.0.0.0 Mobile Safari/537.36";

    private static final Pattern CHANNEL_ID = Pattern.compile("(UC[A-Za-z0-9_\\-]{22})");
    private static final Pattern JSON_CHANNEL_ID =
            Pattern.compile("\"channelId\"\\s*:\\s*\"(UC[A-Za-z0-9_\\-]{22})\"");
    private static final Pattern ITEMPROP_ID =
            Pattern.compile("itemprop=\"identifier\"\\s+content=\"(UC[A-Za-z0-9_\\-]{22})\"");
    private static final Pattern CANONICAL =
            Pattern.compile("youtube\\.com/channel/(UC[A-Za-z0-9_\\-]{22})");
    private static final Pattern OG_TITLE =
            Pattern.compile("<meta[^>]+property=\"og:title\"[^>]+content=\"([^\"]*)\"");
    private static final Pattern OG_TITLE_REV =
            Pattern.compile("<meta[^>]+content=\"([^\"]*)\"[^>]+property=\"og:title\"");
    private static final Pattern HTML_TITLE =
            Pattern.compile("<title>([^<]*)</title>");

    private Rss() {
    }

    // ---------------------------------------------------------------- network

    public static String httpGet(String urlString) throws IOException {
        HttpURLConnection conn = null;
        InputStream in = null;
        try {
            URL url = new URL(urlString);
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(20000);
            conn.setReadTimeout(20000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", UA);
            conn.setRequestProperty("Accept-Language", "ar,en-US;q=0.8,en;q=0.6");

            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new IOException("HTTP " + code);
            }

            in = conn.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            int total = 0;
            while ((read = in.read(buffer)) != -1) {
                total += read;
                if (total > 8 * 1024 * 1024) {
                    break;
                }
                out.write(buffer, 0, read);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (IOException ignored) {
                }
            }
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    public static List<Video> fetchFeed(String channelId) {
        List<Video> videos = new ArrayList<>();
        if (channelId == null || channelId.isEmpty()) {
            return videos;
        }
        try {
            String url = "https://www.youtube.com/feeds/videos.xml?channel_id=" + channelId;
            String xml = httpGet(url);
            parseFeed(xml, channelId, videos);
        } catch (Exception ignored) {
            // A network hiccup or a broken feed simply means "no news this time".
        }
        return videos;
    }

    // ------------------------------------------------------------------ parse

    private static void parseFeed(String xml, String channelId, List<Video> into) throws Exception {
        XmlPullParser parser = Xml.newPullParser();
        try {
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false);
        } catch (Exception ignored) {
        }
        parser.setInput(new StringReader(xml));

        boolean inEntry = false;
        boolean inAuthor = false;
        boolean inMediaGroup = false;
        String videoId = null;
        String title = null;
        String author = null;
        String published = null;

        int event = parser.getEventType();
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                String name = local(parser.getName());
                if ("entry".equals(name)) {
                    inEntry = true;
                    inAuthor = false;
                    inMediaGroup = false;
                    videoId = null;
                    title = null;
                    author = null;
                    published = null;
                } else if (inEntry) {
                    if ("group".equals(name)) {
                        inMediaGroup = true;
                    } else if ("author".equals(name)) {
                        inAuthor = true;
                    } else if (!inMediaGroup) {
                        if ("videoId".equals(name)) {
                            videoId = readText(parser);
                        } else if ("title".equals(name)) {
                            title = readText(parser);
                        } else if ("published".equals(name)) {
                            published = readText(parser);
                        } else if ("name".equals(name) && inAuthor) {
                            author = readText(parser);
                        }
                    }
                }
            } else if (event == XmlPullParser.END_TAG) {
                String name = local(parser.getName());
                if ("group".equals(name)) {
                    inMediaGroup = false;
                } else if ("author".equals(name)) {
                    inAuthor = false;
                } else if ("entry".equals(name)) {
                    if (videoId != null && !videoId.isEmpty()) {
                        into.add(new Video(videoId, title, author, channelId, parseDate(published)));
                    }
                    inEntry = false;
                }
            }
            event = parser.next();
        }
    }

    private static String local(String name) {
        if (name == null) {
            return "";
        }
        int colon = name.indexOf(':');
        return colon >= 0 ? name.substring(colon + 1) : name;
    }

    private static String readText(XmlPullParser parser) {
        try {
            String text = parser.nextText();
            return text == null ? "" : text.trim();
        } catch (Exception e) {
            return "";
        }
    }

    private static long parseDate(String value) {
        if (value == null || value.isEmpty()) {
            return 0L;
        }
        String[] patterns = new String[]{
                "yyyy-MM-dd'T'HH:mm:ssXXX",
                "yyyy-MM-dd'T'HH:mm:ss'Z'",
                "yyyy-MM-dd'T'HH:mm:ss"
        };
        for (String pattern : patterns) {
            try {
                SimpleDateFormat format = new SimpleDateFormat(pattern, Locale.US);
                Date date = format.parse(value);
                if (date != null) {
                    return date.getTime();
                }
            } catch (Exception ignored) {
            }
        }
        return 0L;
    }

    // --------------------------------------------------------------- resolving

    /**
     * Turns whatever the user typed (an @handle, a channel URL, /c/name, /user/name or a
     * bare UC… id) into a channel id plus its display name.
     */
    public static ChannelStore.Channel resolve(String input) throws IOException {
        String raw = input == null ? "" : input.trim();
        if (raw.isEmpty()) {
            throw new IOException("empty");
        }

        String channelId = null;
        String page = null;

        Matcher direct = CHANNEL_ID.matcher(raw);
        if (direct.find()) {
            channelId = direct.group(1);
            try {
                page = httpGet("https://www.youtube.com/channel/" + channelId);
            } catch (IOException ignored) {
                page = null;
            }
        } else {
            String url = toChannelUrl(raw);
            page = httpGet(url);
            channelId = extractChannelId(page);
            if (channelId == null) {
                throw new IOException("no channel id on page");
            }
        }

        String name = page == null ? null : extractName(page);
        if (name == null || name.isEmpty()) {
            name = channelId;
        }
        return new ChannelStore.Channel(channelId, name);
    }

    private static String toChannelUrl(String raw) {
        String value = raw;
        if (value.startsWith("@")) {
            return "https://www.youtube.com/" + value;
        }
        String lower = value.toLowerCase(Locale.US);
        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            return value;
        }
        if (lower.startsWith("youtube.com") || lower.startsWith("www.youtube.com")
                || lower.startsWith("m.youtube.com")) {
            return "https://" + value;
        }
        if (lower.startsWith("c/") || lower.startsWith("user/") || lower.startsWith("channel/")) {
            return "https://www.youtube.com/" + value;
        }
        return "https://www.youtube.com/@" + value;
    }

    private static String extractChannelId(String html) {
        if (html == null) {
            return null;
        }
        Matcher m = ITEMPROP_ID.matcher(html);
        if (m.find()) {
            return m.group(1);
        }
        m = JSON_CHANNEL_ID.matcher(html);
        if (m.find()) {
            return m.group(1);
        }
        m = CANONICAL.matcher(html);
        if (m.find()) {
            return m.group(1);
        }
        return null;
    }

    private static String extractName(String html) {
        if (html == null) {
            return null;
        }
        Matcher m = OG_TITLE.matcher(html);
        if (m.find()) {
            return unescape(m.group(1)).trim();
        }
        m = OG_TITLE_REV.matcher(html);
        if (m.find()) {
            return unescape(m.group(1)).trim();
        }
        m = HTML_TITLE.matcher(html);
        if (m.find()) {
            String title = unescape(m.group(1)).trim();
            if (title.endsWith(" - YouTube")) {
                title = title.substring(0, title.length() - " - YouTube".length());
            }
            return title.trim();
        }
        return null;
    }

    private static String unescape(String value) {
        String text = value;
        text = text.replace("&amp;", "&");
        text = text.replace("&quot;", "\"");
        text = text.replace("&#39;", "'");
        text = text.replace("&apos;", "'");
        text = text.replace("&lt;", "<");
        text = text.replace("&gt;", ">");
        return text;
    }
}
