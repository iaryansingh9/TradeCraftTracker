package main

import (
	"bytes"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
)

func TestStateStoreAndHandler(t *testing.T) {
	dir := t.TempDir()
	store, err := NewStateStore(dir)
	if err != nil {
		t.Fatalf("NewStateStore failed: %v", err)
	}

	indexHTML, err := embeddedAssets.ReadFile("web/index.html")
	if err != nil {
		t.Fatalf("embedded asset missing: %v", err)
	}
	handler := buildAppHandler(store, indexHTML)

	// 1. Initial GET / serves HTML with desktop mode injected
	req := httptest.NewRequest(http.MethodGet, "/", nil)
	rec := httptest.NewRecorder()
	handler.ServeHTTP(rec, req)
	if rec.Code != http.StatusOK {
		t.Fatalf("expected 200, got %d", rec.Code)
	}
	body := rec.Body.String()
	if !strings.Contains(body, "Trade Craft Tracker") {
		t.Fatalf("HTML missing Trade Craft Tracker title")
	}
	if !strings.Contains(body, "window.__DESKTOP_MODE__=true") {
		t.Fatalf("HTML missing desktop mode script injection")
	}

	// 2. POST /api/state persists JSON cleanly
	payload := []byte(`{"startingCapital":250,"theme":"light","trades":[{"id":"1","result":"W","amount":10,"payout":90}]}`)
	postReq := httptest.NewRequest(http.MethodPost, "/api/state", bytes.NewReader(payload))
	postRec := httptest.NewRecorder()
	handler.ServeHTTP(postRec, postReq)
	if postRec.Code != http.StatusOK {
		t.Fatalf("expected 200 on POST /api/state, got %d", postRec.Code)
	}

	// 3. GET /api/state returns saved state
	getReq := httptest.NewRequest(http.MethodGet, "/api/state", nil)
	getRec := httptest.NewRecorder()
	handler.ServeHTTP(getRec, getReq)
	if getRec.Code != http.StatusOK || !strings.Contains(getRec.Body.String(), `"startingCapital":250`) {
		t.Fatalf("expected saved state, got %s", getRec.Body.String())
	}

	// 4. Subsequent GET / injects saved initial state
	req2 := httptest.NewRequest(http.MethodGet, "/", nil)
	rec2 := httptest.NewRecorder()
	handler.ServeHTTP(rec2, req2)
	if !strings.Contains(rec2.Body.String(), `window.__DESKTOP_INITIAL_STATE__=`) {
		t.Fatalf("HTML missing injected initial state on reload")
	}

	// 5. Invalid JSON rejected
	badReq := httptest.NewRequest(http.MethodPost, "/api/state", strings.NewReader("{bad"))
	badRec := httptest.NewRecorder()
	handler.ServeHTTP(badRec, badReq)
	if badRec.Code != http.StatusBadRequest {
		t.Fatalf("expected 400 on invalid JSON, got %d", badRec.Code)
	}
}

func TestAboutMetadata(t *testing.T) {
	about := formatAboutText()
	for _, want := range []string{
		"Trade Craft Tracker",
		AppVersion,
		"Aryan Craft",
		"@iaryansingh9",
		"https://github.com/iaryansingh9",
		"https://iaryansingh9.github.io/TradeCraftTracker/",
		"https://github.com/iaryansingh9/TradeCraftTracker",
		"https://github.com/iaryansingh9/TradeCraftTracker/releases",
	} {
		if !strings.Contains(about, want) {
			t.Fatalf("formatAboutText() missing %q\nOutput:\n%s", want, about)
		}
	}
}
