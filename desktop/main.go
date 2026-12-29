package main

import (
	"bytes"
	"context"
	"embed"
	"encoding/json"
	"errors"
	"flag"
	"fmt"
	"io"
	"net"
	"net/http"
	"os"
	"os/exec"
	"os/signal"
	"path/filepath"
	"runtime"
	"sync"
	"syscall"
	"time"
)

const (
	AppName      = "Trade Craft Tracker"
	AppVersion   = "2.0.0"
	AuthorName   = "Aryan Craft"
	AuthorHandle = "@iaryansingh9"
	AuthorGitHub = "https://github.com/iaryansingh9"
	WebsiteURL   = "https://iaryansingh9.github.io/TradeCraftTracker/"
	RepoURL      = "https://github.com/iaryansingh9/TradeCraftTracker"
	ReleasesURL  = "https://github.com/iaryansingh9/TradeCraftTracker/releases"
)

func formatAboutText() string {
	return fmt.Sprintf(
		"%s v%s (100%% Offline • MIT License)\nDeveloper / Author: %s (%s)\nGitHub Profile: %s\nOfficial Website: %s\nGitHub Repository: %s\nLatest Releases: %s\n",
		AppName, AppVersion, AuthorName, AuthorHandle, AuthorGitHub, WebsiteURL, RepoURL, ReleasesURL,
	)
}

//go:embed web/index.html
var embeddedAssets embed.FS

type StateStore struct {
	mu       sync.Mutex
	filePath string
}

func NewStateStore(dir string) (*StateStore, error) {
	if err := os.MkdirAll(dir, 0o755); err != nil {
		return nil, err
	}
	return &StateStore{
		filePath: filepath.Join(dir, "state.json"),
	}, nil
}

func (s *StateStore) Load() ([]byte, error) {
	s.mu.Lock()
	defer s.mu.Unlock()
	data, err := os.ReadFile(s.filePath)
	if errors.Is(err, os.ErrNotExist) {
		return nil, nil
	}
	if err != nil {
		return nil, err
	}
	if !json.Valid(data) {
		return nil, nil
	}
	return data, nil
}

func (s *StateStore) Save(data []byte) error {
	if !json.Valid(data) {
		return errors.New("invalid JSON payload")
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	tmp := s.filePath + ".tmp"
	if err := os.WriteFile(tmp, data, 0o600); err != nil {
		return err
	}
	return os.Rename(tmp, s.filePath)
}

func buildAppHandler(store *StateStore, indexHTML []byte) http.Handler {
	mux := http.NewServeMux()

	mux.HandleFunc("/", func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path != "/" && r.URL.Path != "/index.html" {
			http.NotFound(w, r)
			return
		}
		w.Header().Set("Content-Type", "text/html; charset=utf-8")
		w.Header().Set("Cache-Control", "no-store")
		w.Header().Set("Content-Security-Policy", "default-src 'self' 'unsafe-inline' data: blob:; connect-src 'self'; img-src 'self' data: blob:;")

		initScript := "<script>window.__DESKTOP_MODE__=true;</script>"
		if saved, err := store.Load(); err == nil && len(saved) > 0 {
			initScript = fmt.Sprintf("<script>window.__DESKTOP_MODE__=true;window.__DESKTOP_INITIAL_STATE__=%s;</script>", string(saved))
		}
		out := bytes.Replace(indexHTML, []byte("</head>"), []byte(initScript+"\n</head>"), 1)
		_, _ = w.Write(out)
	})

	mux.HandleFunc("/api/state", func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json; charset=utf-8")
		w.Header().Set("Cache-Control", "no-store")
		switch r.Method {
		case http.MethodGet:
			saved, err := store.Load()
			if err != nil {
				http.Error(w, `{"ok":false}`, http.StatusInternalServerError)
				return
			}
			if len(saved) == 0 {
				_, _ = w.Write([]byte(`{}`))
				return
			}
			_, _ = w.Write(saved)
		case http.MethodPost:
			body, err := io.ReadAll(io.LimitReader(r.Body, 16*1024*1024))
			if err != nil {
				http.Error(w, `{"ok":false,"error":"read error"}`, http.StatusBadRequest)
				return
			}
			if err := store.Save(body); err != nil {
				http.Error(w, `{"ok":false,"error":"invalid json"}`, http.StatusBadRequest)
				return
			}
			_, _ = w.Write([]byte(`{"ok":true}`))
		default:
			http.Error(w, `{"ok":false}`, http.StatusMethodNotAllowed)
		}
	})

	return mux
}

func defaultConfigDir() string {
	base, err := os.UserConfigDir()
	if err != nil || base == "" {
		home, _ := os.UserHomeDir()
		base = filepath.Join(home, ".config")
	}
	return filepath.Join(base, "TradeCraftTracker")
}

func findAppModeBrowser() (string, []string) {
	switch runtime.GOOS {
	case "windows":
		localApp := os.Getenv("LOCALAPPDATA")
		progFiles := os.Getenv("ProgramFiles")
		progFilesX86 := os.Getenv("ProgramFiles(x86)")
		candidates := []string{
			filepath.Join(progFilesX86, "Microsoft", "Edge", "Application", "msedge.exe"),
			filepath.Join(progFiles, "Microsoft", "Edge", "Application", "msedge.exe"),
			filepath.Join(localApp, "Microsoft", "Edge", "Application", "msedge.exe"),
			filepath.Join(progFiles, "Google", "Chrome", "Application", "chrome.exe"),
			filepath.Join(progFilesX86, "Google", "Chrome", "Application", "chrome.exe"),
			filepath.Join(localApp, "Google", "Chrome", "Application", "chrome.exe"),
			filepath.Join(progFiles, "BraveSoftware", "Brave-Browser", "Application", "brave.exe"),
		}
		for _, p := range candidates {
			if p != "" {
				if _, err := os.Stat(p); err == nil {
					return p, nil
				}
			}
		}
		for _, name := range []string{"msedge.exe", "chrome.exe"} {
			if p, err := exec.LookPath(name); err == nil {
				return p, nil
			}
		}
	default:
		for _, name := range []string{"google-chrome", "chromium", "chromium-browser", "microsoft-edge", "brave-browser"} {
			if p, err := exec.LookPath(name); err == nil {
				return p, nil
			}
		}
	}
	return "", nil
}

func launchDesktopWindow(url, profileDir string) (*exec.Cmd, bool) {
	if browserPath, _ := findAppModeBrowser(); browserPath != "" {
		_ = os.MkdirAll(profileDir, 0o755)
		cmd := exec.Command(
			browserPath,
			"--app="+url,
			"--user-data-dir="+profileDir,
			"--window-size=1280,860",
			"--no-first-run",
			"--no-default-browser-check",
		)
		if err := cmd.Start(); err == nil {
			return cmd, true
		}
	}

	var fallback *exec.Cmd
	switch runtime.GOOS {
	case "windows":
		fallback = exec.Command("rundll32", "url.dll,FileProtocolHandler", url)
	case "darwin":
		fallback = exec.Command("open", url)
	default:
		fallback = exec.Command("xdg-open", url)
	}
	_ = fallback.Start()
	return fallback, false
}

func main() {
	portFlag := flag.Int("port", 0, "Fixed loopback port (default: random available port)")
	noOpen := flag.Bool("no-open", false, "Do not automatically open browser/app window")
	showVersion := flag.Bool("version", false, "Print version, author, and official links")
	flag.Parse()

	if *showVersion {
		fmt.Print(formatAboutText())
		return
	}

	indexHTML, err := embeddedAssets.ReadFile("web/index.html")
	if err != nil {
		fmt.Fprintf(os.Stderr, "Failed to load embedded UI: %v\n", err)
		os.Exit(1)
	}

	cfgDir := defaultConfigDir()
	store, err := NewStateStore(cfgDir)
	if err != nil {
		fmt.Fprintf(os.Stderr, "Failed to initialize data directory %s: %v\n", cfgDir, err)
		os.Exit(1)
	}

	ln, err := net.Listen("tcp", fmt.Sprintf("127.0.0.1:%d", *portFlag))
	if err != nil {
		fmt.Fprintf(os.Stderr, "Failed to bind local port: %v\n", err)
		os.Exit(1)
	}
	appURL := "http://" + ln.Addr().String() + "/"
	fmt.Printf("%s v%s (100%% Offline) running at %s\n", AppName, AppVersion, appURL)
	fmt.Printf("Author: %s (%s) • Website: %s • GitHub: %s\n", AuthorName, AuthorHandle, WebsiteURL, RepoURL)
	fmt.Printf("Data directory: %s\n", cfgDir)

	srv := &http.Server{
		Handler:           buildAppHandler(store, indexHTML),
		ReadHeaderTimeout: 5 * time.Second,
	}

	errCh := make(chan error, 1)
	go func() {
		if err := srv.Serve(ln); err != nil && !errors.Is(err, http.ErrServerClosed) {
			errCh <- err
		}
	}()

	sigCh := make(chan os.Signal, 1)
	signal.Notify(sigCh, os.Interrupt, syscall.SIGTERM)

	windowClosed := make(chan struct{})
	if !*noOpen {
		profileDir := filepath.Join(cfgDir, "browser-profile")
		cmd, isDedicatedApp := launchDesktopWindow(appURL, profileDir)
		if isDedicatedApp && cmd != nil {
			go func() {
				started := time.Now()
				_ = cmd.Wait()
				if time.Since(started) > 2*time.Second {
					close(windowClosed)
				}
			}()
		}
	}

	select {
	case <-sigCh:
	case <-windowClosed:
	case err := <-errCh:
		fmt.Fprintf(os.Stderr, "Server error: %v\n", err)
	}

	ctx, cancel := context.WithTimeout(context.Background(), 2*time.Second)
	defer cancel()
	_ = srv.Shutdown(ctx)
}
