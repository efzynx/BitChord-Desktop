package main

import (
	"context"
	"encoding/json"
	"html/template"
	"net/http"
	"net/url"
	"regexp"
	"strings"
	"sync"
	"time"
)

const (
	desktopDownloadHomeURL = "https://bitchord-desktop.my.id"
	oembedCacheTTL         = 6 * time.Hour
	oembedCacheMaxEntries  = 2000
	oembedFetchTimeout     = 1500 * time.Millisecond
)

var validShareIDPattern = regexp.MustCompile(`^[A-Za-z0-9_-]{2,128}$`)

type shareMetadata struct {
	Title     string
	Subtitle  string
	Thumbnail string
}

type cachedShareMetadata struct {
	meta      shareMetadata
	expiresAt time.Time
}

var (
	shareMetaMu    sync.RWMutex
	shareMetaCache = make(map[string]cachedShareMetadata)
	oembedClient   = &http.Client{Timeout: oembedFetchTimeout}
	// Test hook to override live oEmbed HTTP calls in unit tests.
	shareOEmbedFetcher = fetchYouTubeOEmbed
)

type sharePageData struct {
	KindLabel      string
	Title          string
	Subtitle       string
	Thumbnail      string
	CanonicalURL   string
	DeepLink       string
	SafeDeepLink   template.URL
	IntentURI      template.URL
	FallbackWebURL string
	DownloadURL    string
	Valid          bool
}

var shareTemplate = template.Must(template.New("share").Parse(`<!DOCTYPE html>
<html lang="en">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <title>{{if .Valid}}{{.Title}} - BitChord Desktop{{else}}Invalid Link - BitChord Desktop{{end}}</title>
    <meta property="og:site_name" content="BitChord Desktop">
    <meta property="og:type" content="music.song">
    <meta property="og:title" content="{{if .Valid}}{{.Title}}{{else}}BitChord Desktop{{end}}">
    <meta property="og:description" content="{{if .Valid}}{{if .Subtitle}}{{.Subtitle}} · {{end}}Open in BitChord Desktop{{else}}Lossless music player for desktop{{end}}">
    <meta property="og:url" content="{{.CanonicalURL}}">
    {{if .Thumbnail}}<meta property="og:image" content="{{.Thumbnail}}">{{end}}
    <meta name="twitter:card" content="{{if .Thumbnail}}summary_large_image{{else}}summary{{end}}">
    <meta name="twitter:title" content="{{if .Valid}}{{.Title}}{{else}}BitChord Desktop{{end}}">
    <meta name="twitter:description" content="{{if .Valid}}{{if .Subtitle}}{{.Subtitle}} · {{end}}Open in BitChord Desktop{{else}}Lossless music player for desktop{{end}}">
    {{if .Thumbnail}}<meta name="twitter:image" content="{{.Thumbnail}}">{{end}}
    <style>
        * { box-sizing: border-box; margin: 0; padding: 0; }
        body {
            font-family: -apple-system, BlinkMacSystemFont, "SF Pro Display", "Segoe UI", Roboto, sans-serif;
            background: radial-gradient(circle at top, #1f1b2e 0%, #0d0d11 65%);
            color: #ffffff;
            display: flex;
            align-items: center;
            justify-content: center;
            min-height: 100vh;
            padding: 20px;
        }
        .card {
            background: rgba(24, 24, 30, 0.86);
            backdrop-filter: blur(20px);
            -webkit-backdrop-filter: blur(20px);
            border: 1px solid rgba(255, 255, 255, 0.12);
            border-radius: 24px;
            padding: 36px 28px;
            max-width: 420px;
            width: 100%;
            text-align: center;
            box-shadow: 0 24px 64px rgba(0, 0, 0, 0.55);
        }
        .pill {
            display: inline-flex;
            align-items: center;
            gap: 8px;
            padding: 6px 14px;
            border-radius: 999px;
            background: rgba(255, 255, 255, 0.08);
            border: 1px solid rgba(255, 255, 255, 0.10);
            color: #d4d4d8;
            font-size: 12px;
            font-weight: 600;
            letter-spacing: 0.3px;
            margin-bottom: 20px;
        }
        .cover {
            width: 180px;
            height: 180px;
            object-fit: cover;
            border-radius: 16px;
            margin: 0 auto 20px;
            display: block;
            border: 1px solid rgba(255, 255, 255, 0.12);
            box-shadow: 0 12px 32px rgba(0, 0, 0, 0.45);
            background: rgba(255, 255, 255, 0.05);
        }
        h1 {
            font-size: 22px;
            font-weight: 700;
            line-height: 1.3;
            margin-bottom: 6px;
            word-break: break-word;
        }
        .subtitle {
            color: #a1a1aa;
            font-size: 14px;
            line-height: 1.45;
            margin-bottom: 24px;
            word-break: break-word;
        }
        .btn-primary {
            display: block;
            width: 100%;
            padding: 14px 20px;
            border-radius: 14px;
            background: #fa233b;
            color: #ffffff;
            text-decoration: none;
            font-size: 15px;
            font-weight: 600;
            transition: opacity 0.15s ease, transform 0.15s ease;
        }
        .btn-primary:hover { opacity: 0.92; transform: translateY(-1px); }
        .btn-secondary {
            display: block;
            width: 100%;
            margin-top: 10px;
            padding: 12px 20px;
            border-radius: 14px;
            background: rgba(255, 255, 255, 0.07);
            border: 1px solid rgba(255, 255, 255, 0.10);
            color: #e4e4e7;
            text-decoration: none;
            font-size: 14px;
            font-weight: 500;
            transition: background 0.15s ease;
        }
        .btn-secondary:hover { background: rgba(255, 255, 255, 0.12); }
        .footer {
            margin-top: 22px;
            font-size: 12px;
            color: #71717a;
            line-height: 1.6;
        }
        .footer a {
            color: #d4d4d8;
            text-decoration: none;
        }
        .footer a:hover { text-decoration: underline; }
    </style>
</head>
<body>
    <div class="card">
        {{if .Valid}}
            <div class="pill">BitChord Desktop · {{.KindLabel}}</div>
            {{if .Thumbnail}}
                <img class="cover" src="{{.Thumbnail}}" alt="{{.Title}}">
            {{end}}
            <h1>{{.Title}}</h1>
            <p class="subtitle">{{if .Subtitle}}{{.Subtitle}}{{else}}Opening in BitChord Desktop...{{end}}</p>
            <a id="openBtn" class="btn-primary" href="{{.SafeDeepLink}}">Open in BitChord Desktop</a>
            {{if .FallbackWebURL}}
                <a class="btn-secondary" href="{{.FallbackWebURL}}" target="_blank" rel="noopener noreferrer">Open in YouTube Music</a>
            {{end}}
            <p class="footer">
                Didn't open automatically? Click the button above.<br>
                Don't have BitChord Desktop yet? <a href="{{.DownloadURL}}" target="_blank" rel="noopener noreferrer">Download here</a>.
            </p>
            <script>
                (function() {
                    var deepLink = {{.SafeDeepLink}};
                    var intentUri = {{.IntentURI}};
                    function launch() {
                        if (/Android/i.test(navigator.userAgent)) {
                            window.location.href = intentUri;
                        } else {
                            window.location.href = deepLink;
                        }
                    }
                    setTimeout(launch, 120);
                })();
            </script>
        {{else}}
            <div class="pill">BitChord Desktop</div>
            <h1>Invalid Share Link</h1>
            <p class="subtitle">This link is malformed or no longer supported.</p>
            <a class="btn-primary" href="{{.DownloadURL}}">Go to BitChord Desktop</a>
        {{end}}
    </div>
</body>
</html>`))

func isValidShareID(id string) bool {
	return validShareIDPattern.MatchString(id)
}

func sanitizeQueryText(raw string, maxRunes int) string {
	cleaned := strings.TrimSpace(raw)
	if cleaned == "" {
		return ""
	}
	runes := []rune(cleaned)
	if len(runes) > maxRunes {
		return strings.TrimSpace(string(runes[:maxRunes]))
	}
	return cleaned
}

func buildDeepLinkQuery(title, artist string) string {
	q := url.Values{}
	if title != "" {
		q.Set("t", title)
	}
	if artist != "" {
		q.Set("a", artist)
	}
	return q.Encode()
}

func handleShareTrack(w http.ResponseWriter, r *http.Request) {
	rawID := strings.TrimSpace(r.PathValue("id"))
	titleParam := sanitizeQueryText(r.URL.Query().Get("t"), 160)
	artistParam := sanitizeQueryText(r.URL.Query().Get("a"), 120)
	origin := requestOrigin(r)
	canonical := origin + r.URL.RequestURI()

	if strings.EqualFold(rawID, "search") {
		if titleParam == "" && artistParam == "" {
			renderInvalidShare(w, canonical)
			return
		}
		queryStr := buildDeepLinkQuery(titleParam, artistParam)
		deepLink := "bitchord://track/search?" + queryStr
		intentURI := "intent://track/search?" + queryStr + "#Intent;scheme=bitchord;end"
		searchText := strings.TrimSpace(artistParam + " " + titleParam)
		fallbackWeb := "https://music.youtube.com/search?q=" + url.QueryEscape(searchText)
		displayTitle := titleParam
		if displayTitle == "" {
			displayTitle = artistParam
		}
		renderSharePage(w, sharePageData{
			KindLabel:      "Track",
			Title:          displayTitle,
			Subtitle:       artistParam,
			CanonicalURL:   canonical,
			DeepLink:       deepLink,
			SafeDeepLink:   template.URL(deepLink),
			IntentURI:      template.URL(intentURI),
			FallbackWebURL: fallbackWeb,
			DownloadURL:    desktopDownloadHomeURL,
			Valid:          true,
		})
		return
	}

	if !isValidShareID(rawID) {
		renderInvalidShare(w, canonical)
		return
	}

	meta := lookupShareMetadata(r.Context(), "track:"+rawID, "https://www.youtube.com/watch?v="+url.QueryEscape(rawID))
	title := titleParam
	if title == "" {
		title = meta.Title
	}
	if title == "" {
		title = "Shared Track"
	}
	subtitle := artistParam
	if subtitle == "" {
		subtitle = meta.Subtitle
	}
	thumb := meta.Thumbnail
	if thumb == "" && len(rawID) == 11 {
		thumb = "https://i.ytimg.com/vi/" + url.PathEscape(rawID) + "/hqdefault.jpg"
	}

	qs := buildDeepLinkQuery(titleParam, artistParam)
	path := "track/" + url.PathEscape(rawID)
	if qs != "" {
		path += "?" + qs
	}
	deepLink := "bitchord://" + path
	intentURI := "intent://" + path + "#Intent;scheme=bitchord;end"
	renderSharePage(w, sharePageData{
		KindLabel:      "Track",
		Title:          title,
		Subtitle:       subtitle,
		Thumbnail:      thumb,
		CanonicalURL:   canonical,
		DeepLink:       deepLink,
		SafeDeepLink:   template.URL(deepLink),
		IntentURI:      template.URL(intentURI),
		FallbackWebURL: "https://music.youtube.com/watch?v=" + url.QueryEscape(rawID),
		DownloadURL:    desktopDownloadHomeURL,
		Valid:          true,
	})
}

func handleSharePlaylist(w http.ResponseWriter, r *http.Request) {
	rawID := strings.TrimPrefix(strings.TrimSpace(r.PathValue("id")), "VL")
	titleParam := sanitizeQueryText(r.URL.Query().Get("t"), 160)
	origin := requestOrigin(r)
	canonical := origin + r.URL.RequestURI()

	if !isValidShareID(rawID) {
		renderInvalidShare(w, canonical)
		return
	}

	meta := lookupShareMetadata(r.Context(), "playlist:"+rawID, "https://www.youtube.com/playlist?list="+url.QueryEscape(rawID))
	title := titleParam
	if title == "" {
		title = meta.Title
	}
	if title == "" {
		title = "Shared Playlist"
	}
	subtitle := meta.Subtitle
	qs := buildDeepLinkQuery(titleParam, "")
	path := "playlist/" + url.PathEscape(rawID)
	if qs != "" {
		path += "?" + qs
	}
	deepLink := "bitchord://" + path
	intentURI := "intent://" + path + "#Intent;scheme=bitchord;end"
	renderSharePage(w, sharePageData{
		KindLabel:      "Playlist",
		Title:          title,
		Subtitle:       subtitle,
		Thumbnail:      meta.Thumbnail,
		CanonicalURL:   canonical,
		DeepLink:       deepLink,
		SafeDeepLink:   template.URL(deepLink),
		IntentURI:      template.URL(intentURI),
		FallbackWebURL: "https://music.youtube.com/playlist?list=" + url.QueryEscape(rawID),
		DownloadURL:    desktopDownloadHomeURL,
		Valid:          true,
	})
}

func handleShareAlbum(w http.ResponseWriter, r *http.Request) {
	rawID := strings.TrimSpace(r.PathValue("id"))
	titleParam := sanitizeQueryText(r.URL.Query().Get("t"), 160)
	artistParam := sanitizeQueryText(r.URL.Query().Get("a"), 120)
	origin := requestOrigin(r)
	canonical := origin + r.URL.RequestURI()

	if !isValidShareID(rawID) {
		renderInvalidShare(w, canonical)
		return
	}

	title := titleParam
	if title == "" {
		title = "Shared Album"
	}
	qs := buildDeepLinkQuery(titleParam, artistParam)
	path := "album/" + url.PathEscape(rawID)
	if qs != "" {
		path += "?" + qs
	}
	deepLink := "bitchord://" + path
	intentURI := "intent://" + path + "#Intent;scheme=bitchord;end"
	renderSharePage(w, sharePageData{
		KindLabel:      "Album",
		Title:          title,
		Subtitle:       artistParam,
		CanonicalURL:   canonical,
		DeepLink:       deepLink,
		SafeDeepLink:   template.URL(deepLink),
		IntentURI:      template.URL(intentURI),
		FallbackWebURL: "https://music.youtube.com/browse/" + url.PathEscape(rawID),
		DownloadURL:    desktopDownloadHomeURL,
		Valid:          true,
	})
}

func handleShareArtist(w http.ResponseWriter, r *http.Request) {
	rawID := strings.TrimSpace(r.PathValue("id"))
	nameParam := sanitizeQueryText(r.URL.Query().Get("t"), 120)
	origin := requestOrigin(r)
	canonical := origin + r.URL.RequestURI()

	if !isValidShareID(rawID) {
		renderInvalidShare(w, canonical)
		return
	}

	title := nameParam
	if title == "" {
		title = "Shared Artist"
	}
	qs := buildDeepLinkQuery(nameParam, "")
	path := "artist/" + url.PathEscape(rawID)
	if qs != "" {
		path += "?" + qs
	}
	deepLink := "bitchord://" + path
	intentURI := "intent://" + path + "#Intent;scheme=bitchord;end"
	renderSharePage(w, sharePageData{
		KindLabel:      "Artist",
		Title:          title,
		CanonicalURL:   canonical,
		DeepLink:       deepLink,
		SafeDeepLink:   template.URL(deepLink),
		IntentURI:      template.URL(intentURI),
		FallbackWebURL: "https://music.youtube.com/channel/" + url.PathEscape(rawID),
		DownloadURL:    desktopDownloadHomeURL,
		Valid:          true,
	})
}

func renderSharePage(w http.ResponseWriter, data sharePageData) {
	w.Header().Set("Content-Type", "text/html; charset=utf-8")
	w.Header().Set("Cache-Control", "public, max-age=300")
	w.WriteHeader(http.StatusOK)
	_ = shareTemplate.Execute(w, data)
}

func renderInvalidShare(w http.ResponseWriter, canonical string) {
	w.Header().Set("Content-Type", "text/html; charset=utf-8")
	w.WriteHeader(http.StatusBadRequest)
	_ = shareTemplate.Execute(w, sharePageData{
		CanonicalURL: canonical,
		DownloadURL:  desktopDownloadHomeURL,
		Valid:        false,
	})
}

func lookupShareMetadata(ctx context.Context, cacheKey string, targetURL string) shareMetadata {
	now := time.Now()
	shareMetaMu.RLock()
	if entry, ok := shareMetaCache[cacheKey]; ok && now.Before(entry.expiresAt) {
		shareMetaMu.RUnlock()
		return entry.meta
	}
	shareMetaMu.RUnlock()

	fetched := shareOEmbedFetcher(ctx, targetURL)

	shareMetaMu.Lock()
	if len(shareMetaCache) >= oembedCacheMaxEntries {
		for k, v := range shareMetaCache {
			if now.After(v.expiresAt) {
				delete(shareMetaCache, k)
			}
		}
		if len(shareMetaCache) >= oembedCacheMaxEntries {
			shareMetaCache = make(map[string]cachedShareMetadata)
		}
	}
	ttl := oembedCacheTTL
	if fetched.Title == "" {
		ttl = 5 * time.Minute
	}
	shareMetaCache[cacheKey] = cachedShareMetadata{
		meta:      fetched,
		expiresAt: now.Add(ttl),
	}
	shareMetaMu.Unlock()
	return fetched
}

func fetchYouTubeOEmbed(ctx context.Context, targetURL string) shareMetadata {
	endpoint := "https://www.youtube.com/oembed?format=json&url=" + url.QueryEscape(targetURL)
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, endpoint, nil)
	if err != nil {
		return shareMetadata{}
	}
	req.Header.Set("User-Agent", "BitChord-Share/1.0")
	resp, err := oembedClient.Do(req)
	if err != nil {
		return shareMetadata{}
	}
	defer resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		return shareMetadata{}
	}
	var payload struct {
		Title        string `json:"title"`
		AuthorName   string `json:"author_name"`
		ThumbnailURL string `json:"thumbnail_url"`
	}
	if err := json.NewDecoder(resp.Body).Decode(&payload); err != nil {
		return shareMetadata{}
	}
	subtitle := strings.TrimSuffix(strings.TrimSpace(payload.AuthorName), " - Topic")
	return shareMetadata{
		Title:     strings.TrimSpace(payload.Title),
		Subtitle:  strings.TrimSpace(subtitle),
		Thumbnail: strings.TrimSpace(payload.ThumbnailURL),
	}
}
