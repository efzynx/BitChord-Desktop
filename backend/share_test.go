package main

import (
	"context"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
)

func TestShareTrackLandingRendersOpenGraphAndDeepLink(t *testing.T) {
	origFetcher := shareOEmbedFetcher
	defer func() {
		shareOEmbedFetcher = origFetcher
		shareMetaMu.Lock()
		shareMetaCache = make(map[string]cachedShareMetadata)
		shareMetaMu.Unlock()
	}()
	shareOEmbedFetcher = func(_ context.Context, _ string) shareMetadata {
		return shareMetadata{
			Title:     "Numb",
			Subtitle:  "Linkin Park",
			Thumbnail: "https://i.ytimg.com/vi/kXYiU_JCYtU/hqdefault.jpg",
		}
	}

	mux := http.NewServeMux()
	mux.HandleFunc("GET /track/{id}", handleShareTrack)

	req := httptest.NewRequest(http.MethodGet, "https://share.bitchord-desktop.my.id/track/kXYiU_JCYtU", nil)
	rec := httptest.NewRecorder()
	mux.ServeHTTP(rec, req)

	if rec.Code != http.StatusOK {
		t.Fatalf("expected 200, got %d", rec.Code)
	}
	body := rec.Body.String()
	for _, want := range []string{
		`og:title" content="Numb"`,
		`Linkin Park`,
		`bitchord://track/kXYiU_JCYtU`,
		`https://music.youtube.com/watch?v=kXYiU_JCYtU`,
		`https://bitchord-desktop.my.id`,
	} {
		if !strings.Contains(body, want) {
			t.Errorf("expected response body to contain %q", want)
		}
	}
}

func TestShareTrackSearchSupportsNonYouTubeTracks(t *testing.T) {
	mux := http.NewServeMux()
	mux.HandleFunc("GET /track/{id}", handleShareTrack)

	req := httptest.NewRequest(
		http.MethodGet,
		"https://share.bitchord-desktop.my.id/track/search?t=Super+Shy&a=NewJeans",
		nil,
	)
	rec := httptest.NewRecorder()
	mux.ServeHTTP(rec, req)

	if rec.Code != http.StatusOK {
		t.Fatalf("expected 200, got %d", rec.Code)
	}
	body := rec.Body.String()
	if !strings.Contains(body, `href="bitchord://track/search?a=NewJeans&amp;t=Super&#43;Shy"`) {
		t.Errorf("expected search deep link in response, got:\n%s", body)
	}
}

func TestSharePlaylistAlbumArtistAndValidation(t *testing.T) {
	origFetcher := shareOEmbedFetcher
	defer func() {
		shareOEmbedFetcher = origFetcher
		shareMetaMu.Lock()
		shareMetaCache = make(map[string]cachedShareMetadata)
		shareMetaMu.Unlock()
	}()
	shareOEmbedFetcher = func(_ context.Context, _ string) shareMetadata {
		return shareMetadata{Title: "Late Night Mix", Subtitle: "BitChord"}
	}

	mux := http.NewServeMux()
	mux.HandleFunc("GET /playlist/{id}", handleSharePlaylist)
	mux.HandleFunc("GET /album/{id}", handleShareAlbum)
	mux.HandleFunc("GET /artist/{id}", handleShareArtist)

	// Playlist strips optional VL prefix
	reqPl := httptest.NewRequest(http.MethodGet, "https://share.bitchord-desktop.my.id/playlist/VLPL12345", nil)
	recPl := httptest.NewRecorder()
	mux.ServeHTTP(recPl, reqPl)
	if recPl.Code != http.StatusOK || !strings.Contains(recPl.Body.String(), "bitchord://playlist/PL12345") {
		t.Fatalf("unexpected playlist response: status=%d", recPl.Code)
	}

	// Album carries title/artist metadata
	reqAlb := httptest.NewRequest(http.MethodGet, "https://share.bitchord-desktop.my.id/album/MPREb_abc123?t=Hybrid+Theory&a=Linkin+Park", nil)
	recAlb := httptest.NewRecorder()
	mux.ServeHTTP(recAlb, reqAlb)
	if recAlb.Code != http.StatusOK ||
		!strings.Contains(recAlb.Body.String(), "Hybrid Theory") ||
		!strings.Contains(recAlb.Body.String(), "bitchord://album/MPREb_abc123") {
		t.Fatalf("unexpected album response: status=%d", recAlb.Code)
	}

	// Invalid ID rejected with 400
	reqBad := httptest.NewRequest(http.MethodGet, "https://share.bitchord-desktop.my.id/album/x", nil)
	recBad := httptest.NewRecorder()
	mux.ServeHTTP(recBad, reqBad)
	if recBad.Code != http.StatusBadRequest {
		t.Fatalf("expected 400 for invalid id, got %d", recBad.Code)
	}
}
