#include <jni.h>
#include <dlfcn.h>
#include <pthread.h>
#include <sched.h>
#include <sys/resource.h>
#include <sys/syscall.h>
#include <unistd.h>

#include <algorithm>
#include <atomic>
#include <cctype>
#include <cerrno>
#include <chrono>
#include <cmath>
#include <condition_variable>
#include <cstdint>
#include <cstring>
#include <limits>
#include <mutex>
#include <string>
#include <vector>

namespace {

// Minimal ALSA PCM / Ctl / Mixer ABI definitions loaded dynamically from libasound.so.2 so builds
// have no compile-time dependency on alsa-lib development headers across Linux distros and CI.
struct snd_pcm_t;
struct snd_pcm_hw_params_t;
struct snd_pcm_sw_params_t;
struct snd_ctl_t;
struct snd_ctl_card_info_t;
struct snd_pcm_info_t;
struct snd_mixer_t;
struct snd_mixer_elem_t;

using snd_pcm_uframes_t = unsigned long;
using snd_pcm_sframes_t = long;

constexpr int kStreamPlayback = 0;
constexpr int kAccessRwInterleaved = 3;
constexpr int kFormatS16Le = 2;
constexpr int kFormatS24Le = 6;
constexpr int kFormatS32Le = 10;
constexpr int kFormatS243Le = 32;

struct AlsaApi {
    void* handle = nullptr;
    bool loaded = false;

    int (*pcm_open)(snd_pcm_t**, const char*, int, int) = nullptr;
    int (*pcm_close)(snd_pcm_t*) = nullptr;
    int (*pcm_prepare)(snd_pcm_t*) = nullptr;
    int (*pcm_start)(snd_pcm_t*) = nullptr;
    int (*pcm_drop)(snd_pcm_t*) = nullptr;
    int (*pcm_drain)(snd_pcm_t*) = nullptr;
    int (*pcm_pause)(snd_pcm_t*, int) = nullptr;
    int (*pcm_resume)(snd_pcm_t*) = nullptr;
    int (*pcm_delay)(snd_pcm_t*, snd_pcm_sframes_t*) = nullptr;
    snd_pcm_sframes_t (*pcm_writei)(snd_pcm_t*, const void*, snd_pcm_uframes_t) = nullptr;
    int (*pcm_recover)(snd_pcm_t*, int, int) = nullptr;
    const char* (*strerror_fn)(int) = nullptr;

    int (*hw_params_malloc)(snd_pcm_hw_params_t**) = nullptr;
    void (*hw_params_free)(snd_pcm_hw_params_t*) = nullptr;
    int (*hw_params_any)(snd_pcm_t*, snd_pcm_hw_params_t*) = nullptr;
    int (*hw_params_set_access)(snd_pcm_t*, snd_pcm_hw_params_t*, int) = nullptr;
    int (*hw_params_test_format)(snd_pcm_t*, snd_pcm_hw_params_t*, int) = nullptr;
    int (*hw_params_set_format)(snd_pcm_t*, snd_pcm_hw_params_t*, int) = nullptr;
    int (*hw_params_set_channels)(snd_pcm_t*, snd_pcm_hw_params_t*, unsigned int) = nullptr;
    int (*hw_params_set_rate_resample)(snd_pcm_t*, snd_pcm_hw_params_t*, unsigned int) = nullptr;
    int (*hw_params_test_rate)(snd_pcm_t*, snd_pcm_hw_params_t*, unsigned int, int) = nullptr;
    int (*hw_params_set_rate)(snd_pcm_t*, snd_pcm_hw_params_t*, unsigned int, int) = nullptr;
    int (*hw_params_set_buffer_time_near)(snd_pcm_t*, snd_pcm_hw_params_t*, unsigned int*, int*) = nullptr;
    int (*hw_params_set_period_time_near)(snd_pcm_t*, snd_pcm_hw_params_t*, unsigned int*, int*) = nullptr;
    int (*hw_params_get_buffer_size)(const snd_pcm_hw_params_t*, snd_pcm_uframes_t*) = nullptr;
    int (*hw_params_get_period_size)(const snd_pcm_hw_params_t*, snd_pcm_uframes_t*, int*) = nullptr;
    int (*hw_params)(snd_pcm_t*, snd_pcm_hw_params_t*) = nullptr;
    int (*hw_params_can_pause)(const snd_pcm_hw_params_t*) = nullptr;

    bool sw_params_ready = false;
    int (*sw_params_malloc)(snd_pcm_sw_params_t**) = nullptr;
    void (*sw_params_free)(snd_pcm_sw_params_t*) = nullptr;
    int (*sw_params_current)(snd_pcm_t*, snd_pcm_sw_params_t*) = nullptr;
    int (*sw_params_set_start_threshold)(snd_pcm_t*, snd_pcm_sw_params_t*, snd_pcm_uframes_t) = nullptr;
    int (*sw_params_set_avail_min)(snd_pcm_t*, snd_pcm_sw_params_t*, snd_pcm_uframes_t) = nullptr;
    int (*sw_params)(snd_pcm_t*, snd_pcm_sw_params_t*) = nullptr;

    int (*card_next)(int*) = nullptr;
    int (*ctl_open)(snd_ctl_t**, const char*, int) = nullptr;
    int (*ctl_close)(snd_ctl_t*) = nullptr;
    int (*ctl_card_info_malloc)(snd_ctl_card_info_t**) = nullptr;
    void (*ctl_card_info_free)(snd_ctl_card_info_t*) = nullptr;
    int (*ctl_card_info)(snd_ctl_t*, snd_ctl_card_info_t*) = nullptr;
    const char* (*ctl_card_info_get_name)(const snd_ctl_card_info_t*) = nullptr;
    int (*ctl_pcm_next_device)(snd_ctl_t*, int*) = nullptr;
    int (*ctl_pcm_info)(snd_ctl_t*, snd_pcm_info_t*) = nullptr;
    int (*pcm_info_malloc)(snd_pcm_info_t**) = nullptr;
    void (*pcm_info_free)(snd_pcm_info_t*) = nullptr;
    void (*pcm_info_set_device)(snd_pcm_info_t*, unsigned int) = nullptr;
    void (*pcm_info_set_subdevice)(snd_pcm_info_t*, unsigned int) = nullptr;
    void (*pcm_info_set_stream)(snd_pcm_info_t*, int) = nullptr;
    const char* (*pcm_info_get_name)(const snd_pcm_info_t*) = nullptr;

    bool mixer_ready = false;
    int (*mixer_open)(snd_mixer_t**, int) = nullptr;
    int (*mixer_close)(snd_mixer_t*) = nullptr;
    int (*mixer_attach)(snd_mixer_t*, const char*) = nullptr;
    int (*mixer_selem_register)(snd_mixer_t*, void*, void**) = nullptr;
    int (*mixer_load)(snd_mixer_t*) = nullptr;
    snd_mixer_elem_t* (*mixer_first_elem)(snd_mixer_t*) = nullptr;
    snd_mixer_elem_t* (*mixer_elem_next)(snd_mixer_elem_t*) = nullptr;
    const char* (*mixer_selem_get_name)(snd_mixer_elem_t*) = nullptr;
    int (*mixer_selem_has_playback_volume)(snd_mixer_elem_t*) = nullptr;
    int (*mixer_selem_has_playback_switch)(snd_mixer_elem_t*) = nullptr;
    int (*mixer_selem_get_playback_switch)(snd_mixer_elem_t*, int, int*) = nullptr;
    int (*mixer_selem_set_playback_switch_all)(snd_mixer_elem_t*, int) = nullptr;
    int (*mixer_selem_get_playback_dB_range)(snd_mixer_elem_t*, long*, long*) = nullptr;
    int (*mixer_selem_get_playback_dB)(snd_mixer_elem_t*, int, long*) = nullptr;
    int (*mixer_selem_set_playback_dB_all)(snd_mixer_elem_t*, long, int) = nullptr;

    template <typename T>
    bool sym(T& fn, const char* name) {
        fn = reinterpret_cast<T>(dlsym(handle, name));
        return fn != nullptr;
    }

    bool init() {
        if (loaded) return handle != nullptr;
        loaded = true;
        handle = dlopen("libasound.so.2", RTLD_LAZY | RTLD_LOCAL);
        if (handle == nullptr) handle = dlopen("libasound.so", RTLD_LAZY | RTLD_LOCAL);
        if (handle == nullptr) return false;

        const bool ok =
            sym(pcm_open, "snd_pcm_open") &&
            sym(pcm_close, "snd_pcm_close") &&
            sym(pcm_prepare, "snd_pcm_prepare") &&
            sym(pcm_start, "snd_pcm_start") &&
            sym(pcm_drop, "snd_pcm_drop") &&
            sym(pcm_drain, "snd_pcm_drain") &&
            sym(pcm_pause, "snd_pcm_pause") &&
            sym(pcm_resume, "snd_pcm_resume") &&
            sym(pcm_delay, "snd_pcm_delay") &&
            sym(pcm_writei, "snd_pcm_writei") &&
            sym(pcm_recover, "snd_pcm_recover") &&
            sym(strerror_fn, "snd_strerror") &&
            sym(hw_params_malloc, "snd_pcm_hw_params_malloc") &&
            sym(hw_params_free, "snd_pcm_hw_params_free") &&
            sym(hw_params_any, "snd_pcm_hw_params_any") &&
            sym(hw_params_set_access, "snd_pcm_hw_params_set_access") &&
            sym(hw_params_test_format, "snd_pcm_hw_params_test_format") &&
            sym(hw_params_set_format, "snd_pcm_hw_params_set_format") &&
            sym(hw_params_set_channels, "snd_pcm_hw_params_set_channels") &&
            sym(hw_params_set_rate_resample, "snd_pcm_hw_params_set_rate_resample") &&
            sym(hw_params_test_rate, "snd_pcm_hw_params_test_rate") &&
            sym(hw_params_set_rate, "snd_pcm_hw_params_set_rate") &&
            sym(hw_params_set_buffer_time_near, "snd_pcm_hw_params_set_buffer_time_near") &&
            sym(hw_params_set_period_time_near, "snd_pcm_hw_params_set_period_time_near") &&
            sym(hw_params_get_buffer_size, "snd_pcm_hw_params_get_buffer_size") &&
            sym(hw_params, "snd_pcm_hw_params") &&
            sym(hw_params_can_pause, "snd_pcm_hw_params_can_pause") &&
            sym(card_next, "snd_card_next") &&
            sym(ctl_open, "snd_ctl_open") &&
            sym(ctl_close, "snd_ctl_close") &&
            sym(ctl_card_info_malloc, "snd_ctl_card_info_malloc") &&
            sym(ctl_card_info_free, "snd_ctl_card_info_free") &&
            sym(ctl_card_info, "snd_ctl_card_info") &&
            sym(ctl_card_info_get_name, "snd_ctl_card_info_get_name") &&
            sym(ctl_pcm_next_device, "snd_ctl_pcm_next_device") &&
            sym(ctl_pcm_info, "snd_ctl_pcm_info") &&
            sym(pcm_info_malloc, "snd_pcm_info_malloc") &&
            sym(pcm_info_free, "snd_pcm_info_free") &&
            sym(pcm_info_set_device, "snd_pcm_info_set_device") &&
            sym(pcm_info_set_subdevice, "snd_pcm_info_set_subdevice") &&
            sym(pcm_info_set_stream, "snd_pcm_info_set_stream") &&
            sym(pcm_info_get_name, "snd_pcm_info_get_name");

        if (!ok) {
            dlclose(handle);
            handle = nullptr;
            return false;
        }
        sw_params_ready =
            sym(hw_params_get_period_size, "snd_pcm_hw_params_get_period_size") &&
            sym(sw_params_malloc, "snd_pcm_sw_params_malloc") &&
            sym(sw_params_free, "snd_pcm_sw_params_free") &&
            sym(sw_params_current, "snd_pcm_sw_params_current") &&
            sym(sw_params_set_start_threshold, "snd_pcm_sw_params_set_start_threshold") &&
            sym(sw_params_set_avail_min, "snd_pcm_sw_params_set_avail_min") &&
            sym(sw_params, "snd_pcm_sw_params");
        mixer_ready =
            sym(mixer_open, "snd_mixer_open") &&
            sym(mixer_close, "snd_mixer_close") &&
            sym(mixer_attach, "snd_mixer_attach") &&
            sym(mixer_selem_register, "snd_mixer_selem_register") &&
            sym(mixer_load, "snd_mixer_load") &&
            sym(mixer_first_elem, "snd_mixer_first_elem") &&
            sym(mixer_elem_next, "snd_mixer_elem_next") &&
            sym(mixer_selem_get_name, "snd_mixer_selem_get_name") &&
            sym(mixer_selem_has_playback_volume, "snd_mixer_selem_has_playback_volume") &&
            sym(mixer_selem_has_playback_switch, "snd_mixer_selem_has_playback_switch") &&
            sym(mixer_selem_get_playback_switch, "snd_mixer_selem_get_playback_switch") &&
            sym(mixer_selem_set_playback_switch_all, "snd_mixer_selem_set_playback_switch_all") &&
            sym(mixer_selem_get_playback_dB_range, "snd_mixer_selem_get_playback_dB_range") &&
            sym(mixer_selem_get_playback_dB, "snd_mixer_selem_get_playback_dB") &&
            sym(mixer_selem_set_playback_dB_all, "snd_mixer_selem_set_playback_dB_all");
        return true;
    }
};

AlsaApi g_alsa;
std::mutex g_mutex;
std::mutex g_mixer_mutex;
snd_pcm_t* g_pcm = nullptr;
snd_mixer_t* g_mixer = nullptr;
snd_mixer_elem_t* g_mixer_elem = nullptr;
std::string g_mixer_name;
double g_mixer_min_db = 0.0;
double g_mixer_max_db = 0.0;
bool g_mixer_has_switch = false;
int g_rate = 0;
int g_channels = 0;
int g_container_bytes = 0;
int g_valid_bits = 0;
int g_alsa_format = 0;
bool g_can_pause = false;
bool g_paused = false;
snd_pcm_uframes_t g_buffer_frames = 0;
uint64_t g_written_frames = 0;
uint64_t g_last_played = 0;
std::atomic<uint64_t> g_xrun_count{0};
std::string g_device_id;
std::string g_device_name;
std::string g_last_error;

void set_error(const char* prefix, int err) {
    g_last_error = prefix;
    if (err < 0 && g_alsa.strerror_fn != nullptr) {
        g_last_error += ": ";
        g_last_error += g_alsa.strerror_fn(err);
    }
}

void close_mixer_locked() {
    std::lock_guard<std::mutex> mix_guard(g_mixer_mutex);
    if (g_mixer != nullptr && g_alsa.mixer_close != nullptr) {
        g_alsa.mixer_close(g_mixer);
    }
    g_mixer = nullptr;
    g_mixer_elem = nullptr;
    g_mixer_name.clear();
    g_mixer_min_db = 0.0;
    g_mixer_max_db = 0.0;
    g_mixer_has_switch = false;
}

std::string lowercase_ascii(const char* raw) {
    std::string out;
    if (raw == nullptr) return out;
    for (const char* p = raw; *p != '\0'; ++p) {
        out.push_back(static_cast<char>(std::tolower(static_cast<unsigned char>(*p))));
    }
    return out;
}

std::string mixer_card_from_hw(const std::string& hw_dev) {
    const size_t colon = hw_dev.find(':');
    if (colon == std::string::npos) return "";
    size_t start = colon + 1;
    size_t end = start;
    while (end < hw_dev.size() && std::isdigit(static_cast<unsigned char>(hw_dev[end]))) {
        ++end;
    }
    if (end == start) return "";
    return "hw:" + hw_dev.substr(start, end - start);
}

int score_mixer_element(snd_mixer_elem_t* elem, const std::string& lower_name, bool unmuted) {
    if (lower_name.empty()) return -1;
    if (lower_name.find("mic") != std::string::npos ||
        lower_name.find("capture") != std::string::npos ||
        lower_name.find("boost") != std::string::npos ||
        lower_name.find("beep") != std::string::npos ||
        lower_name.find("loopback") != std::string::npos ||
        lower_name.find("iec958") != std::string::npos) {
        return -1;
    }
    long min_hdb = 0;
    long max_hdb = 0;
    if (g_alsa.mixer_selem_get_playback_dB_range(elem, &min_hdb, &max_hdb) != 0 || max_hdb <= min_hdb) {
        return -1;
    }
    if (lower_name == "master") return 200 + (unmuted ? 20 : 0);
    int score = 110;
    if (lower_name.find("dac") != std::string::npos) {
        score = 180;
    } else if (lower_name.find("headphone") != std::string::npos || lower_name.find("headset") != std::string::npos) {
        score = 170;
    } else if (lower_name == "pcm" || lower_name.find("pcm") != std::string::npos) {
        score = 160;
    } else if (lower_name.find("speaker") != std::string::npos || lower_name.find("front") != std::string::npos || lower_name.find("line") != std::string::npos) {
        score = 140;
    }
    return score + (unmuted ? 25 : 0);
}

struct SelectedMixer {
    snd_mixer_t* mixer = nullptr;
    snd_mixer_elem_t* elem = nullptr;
    std::string name;
    double min_db = 0.0;
    double max_db = 0.0;
    bool has_switch = false;
};

bool open_best_mixer_elem(const std::string& hw_dev, SelectedMixer* out) {
    if (!g_alsa.mixer_ready || out == nullptr) return false;
    const std::string card = mixer_card_from_hw(hw_dev);
    if (card.empty()) return false;

    snd_mixer_t* mixer = nullptr;
    if (g_alsa.mixer_open(&mixer, 0) < 0 || mixer == nullptr) return false;
    if (g_alsa.mixer_attach(mixer, card.c_str()) < 0 ||
        g_alsa.mixer_selem_register(mixer, nullptr, nullptr) < 0 ||
        g_alsa.mixer_load(mixer) < 0) {
        g_alsa.mixer_close(mixer);
        return false;
    }

    snd_mixer_elem_t* best = nullptr;
    int best_score = -1;
    std::string best_name;
    double best_min_db = 0.0;
    double best_max_db = 0.0;
    bool best_has_sw = false;

    for (snd_mixer_elem_t* elem = g_alsa.mixer_first_elem(mixer);
         elem != nullptr;
         elem = g_alsa.mixer_elem_next(elem)) {
        if (!g_alsa.mixer_selem_has_playback_volume(elem)) continue;
        const char* raw_name = g_alsa.mixer_selem_get_name(elem);
        const std::string lower = lowercase_ascii(raw_name);
        const bool has_sw = g_alsa.mixer_selem_has_playback_switch(elem) != 0;
        int sw_val = 1;
        if (has_sw) g_alsa.mixer_selem_get_playback_switch(elem, 0, &sw_val);
        const int score = score_mixer_element(elem, lower, sw_val != 0);
        if (score > best_score) {
            long lo = 0;
            long hi = 0;
            g_alsa.mixer_selem_get_playback_dB_range(elem, &lo, &hi);
            best = elem;
            best_score = score;
            best_name = raw_name != nullptr ? raw_name : "";
            best_min_db = static_cast<double>(lo) / 100.0;
            best_max_db = static_cast<double>(hi) / 100.0;
            best_has_sw = has_sw;
        }
    }

    if (best == nullptr) {
        g_alsa.mixer_close(mixer);
        return false;
    }

    out->mixer = mixer;
    out->elem = best;
    out->name = best_name;
    out->min_db = best_min_db;
    out->max_db = best_max_db;
    out->has_switch = best_has_sw;
    return true;
}

double apply_mixer_db(
    snd_mixer_elem_t* elem,
    double min_db,
    double max_db,
    bool has_switch,
    double db,
    bool mute) {
    if (elem == nullptr) return std::numeric_limits<double>::quiet_NaN();
    if (has_switch) {
        g_alsa.mixer_selem_set_playback_switch_all(elem, mute ? 0 : 1);
    }
    if (!mute) {
        const double clamped = std::clamp(db, min_db, max_db);
        const long target_hdb = static_cast<long>(std::llround(clamped * 100.0));
        if (g_alsa.mixer_selem_set_playback_dB_all(elem, target_hdb, -1) < 0) {
            return std::numeric_limits<double>::quiet_NaN();
        }
    }
    long actual_hdb = 0;
    if (g_alsa.mixer_selem_get_playback_dB(elem, 0, &actual_hdb) != 0) {
        return std::numeric_limits<double>::quiet_NaN();
    }
    return static_cast<double>(actual_hdb) / 100.0;
}

void open_mixer_for_device(const std::string& hw_dev) {
    close_mixer_locked();
    SelectedMixer selected;
    std::lock_guard<std::mutex> mix_guard(g_mixer_mutex);
    if (!open_best_mixer_elem(hw_dev, &selected)) return;

    g_mixer = selected.mixer;
    g_mixer_elem = selected.elem;
    g_mixer_name = selected.name;
    g_mixer_min_db = selected.min_db;
    g_mixer_max_db = selected.max_db;
    g_mixer_has_switch = selected.has_switch;
}

void close_locked() {
    close_mixer_locked();
    if (g_pcm != nullptr) {
        g_alsa.pcm_drop(g_pcm);
        g_alsa.pcm_close(g_pcm);
        g_pcm = nullptr;
    }
    g_rate = 0;
    g_channels = 0;
    g_container_bytes = 0;
    g_valid_bits = 0;
    g_alsa_format = 0;
    g_can_pause = false;
    g_paused = false;
    g_buffer_frames = 0;
    g_written_frames = 0;
    g_last_played = 0;
    g_device_id.clear();
    g_device_name.clear();
}

int format_for_bits(int valid_bits, int container_bits) {
    if (valid_bits == 16 && container_bits == 16) return kFormatS16Le;
    if (valid_bits == 24 && container_bits == 24) return kFormatS243Le;
    if (valid_bits == 24 && container_bits == 32) return kFormatS24Le;
    if (valid_bits == 32 && container_bits == 32) return kFormatS32Le;
    return -1;
}

uint64_t played_frames_locked() {
    if (g_pcm == nullptr) return g_last_played;
    snd_pcm_sframes_t delay = 0;
    if (g_alsa.pcm_delay(g_pcm, &delay) == 0 && delay >= 0) {
        const uint64_t queued = std::min<uint64_t>(static_cast<uint64_t>(delay), g_written_frames);
        const uint64_t played = g_written_frames - queued;
        if (played > g_last_played) g_last_played = played;
    }
    return g_last_played;
}

// Minimal PulseAudio client ABI loaded dynamically from libpulse.so.0 at runtime so Linux shared
// playback routes through PipeWire / PulseAudio (with working OS volume, mute, and multi-app mixing)
// without compile-time header dependencies across Linux distros.
struct pa_threaded_mainloop;
struct pa_mainloop_api;
struct pa_proplist;
struct pa_context;
struct pa_stream;
struct pa_operation;

struct PaSampleSpec {
    int32_t format;
    uint32_t rate;
    uint8_t channels;
};

struct PaBufferAttr {
    uint32_t maxlength;
    uint32_t tlength;
    uint32_t prebuf;
    uint32_t minreq;
    uint32_t fragsize;
};

constexpr int32_t kPaSampleS16Le = 3;
constexpr int32_t kPaSampleFloat32Le = 5;
constexpr int32_t kPaSampleS32Le = 7;

constexpr int kPaContextReady = 4;
constexpr int kPaContextFailed = 5;
constexpr int kPaContextTerminated = 6;

constexpr int kPaStreamReady = 2;
constexpr int kPaStreamFailed = 3;
constexpr int kPaStreamTerminated = 4;

constexpr int kPaOperationRunning = 0;
constexpr uint32_t kPaInvalidIndex = static_cast<uint32_t>(-1);
constexpr int kPaSeekRelative = 0;

constexpr uint32_t kPaStreamInterpolateTiming = 0x0002U;
constexpr uint32_t kPaStreamAutoTimingUpdate = 0x0008U;
constexpr uint32_t kPaStreamAdjustLatency = 0x2000U;

using PaContextNotifyCb = void (*)(pa_context*, void*);
using PaStreamNotifyCb = void (*)(pa_stream*, void*);
using PaStreamRequestCb = void (*)(pa_stream*, size_t, void*);
using PaStreamSuccessCb = void (*)(pa_stream*, int, void*);

struct PulseApi {
    void* handle = nullptr;
    bool loaded = false;

    pa_threaded_mainloop* (*mainloop_new)() = nullptr;
    void (*mainloop_free)(pa_threaded_mainloop*) = nullptr;
    int (*mainloop_start)(pa_threaded_mainloop*) = nullptr;
    void (*mainloop_stop)(pa_threaded_mainloop*) = nullptr;
    void (*mainloop_lock)(pa_threaded_mainloop*) = nullptr;
    void (*mainloop_unlock)(pa_threaded_mainloop*) = nullptr;
    void (*mainloop_wait)(pa_threaded_mainloop*) = nullptr;
    void (*mainloop_signal)(pa_threaded_mainloop*, int) = nullptr;
    pa_mainloop_api* (*mainloop_get_api)(pa_threaded_mainloop*) = nullptr;

    pa_proplist* (*proplist_new)() = nullptr;
    void (*proplist_free)(pa_proplist*) = nullptr;
    int (*proplist_sets)(pa_proplist*, const char*, const char*) = nullptr;

    pa_context* (*context_new_with_proplist)(pa_mainloop_api*, const char*, const pa_proplist*) = nullptr;
    void (*context_unref)(pa_context*) = nullptr;
    int (*context_connect)(pa_context*, const char*, uint32_t, const void*) = nullptr;
    void (*context_disconnect)(pa_context*) = nullptr;
    int (*context_get_state)(const pa_context*) = nullptr;
    void (*context_set_state_callback)(pa_context*, PaContextNotifyCb, void*) = nullptr;
    int (*context_errno)(const pa_context*) = nullptr;
    const char* (*strerror_fn)(int) = nullptr;

    pa_stream* (*stream_new_with_proplist)(
        pa_context*, const char*, const PaSampleSpec*, const void*, const pa_proplist*) = nullptr;
    void (*stream_unref)(pa_stream*) = nullptr;
    int (*stream_disconnect)(pa_stream*) = nullptr;
    int (*stream_get_state)(const pa_stream*) = nullptr;
    void (*stream_set_state_callback)(pa_stream*, PaStreamNotifyCb, void*) = nullptr;
    void (*stream_set_write_callback)(pa_stream*, PaStreamRequestCb, void*) = nullptr;
    int (*stream_connect_playback)(
        pa_stream*, const char*, const PaBufferAttr*, uint32_t, const void*, pa_stream*) = nullptr;
    size_t (*stream_writable_size)(const pa_stream*) = nullptr;
    int (*stream_write)(pa_stream*, const void*, size_t, void (*)(void*), int64_t, int) = nullptr;
    pa_operation* (*stream_cork)(pa_stream*, int, PaStreamSuccessCb, void*) = nullptr;
    pa_operation* (*stream_flush)(pa_stream*, PaStreamSuccessCb, void*) = nullptr;
    pa_operation* (*stream_drain)(pa_stream*, PaStreamSuccessCb, void*) = nullptr;
    int (*stream_get_latency)(pa_stream*, uint64_t*, int*) = nullptr;
    const PaBufferAttr* (*stream_get_buffer_attr)(pa_stream*) = nullptr;
    const char* (*stream_get_device_name)(const pa_stream*) = nullptr;

    int (*operation_get_state)(const pa_operation*) = nullptr;
    void (*operation_unref)(pa_operation*) = nullptr;

    template <typename T>
    bool sym(T& fn, const char* name) {
        fn = reinterpret_cast<T>(dlsym(handle, name));
        return fn != nullptr;
    }

    bool init() {
        if (loaded) return handle != nullptr;
        loaded = true;
        handle = dlopen("libpulse.so.0", RTLD_LAZY | RTLD_LOCAL);
        if (handle == nullptr) handle = dlopen("libpulse.so", RTLD_LAZY | RTLD_LOCAL);
        if (handle == nullptr) return false;

        const bool ok =
            sym(mainloop_new, "pa_threaded_mainloop_new") &&
            sym(mainloop_free, "pa_threaded_mainloop_free") &&
            sym(mainloop_start, "pa_threaded_mainloop_start") &&
            sym(mainloop_stop, "pa_threaded_mainloop_stop") &&
            sym(mainloop_lock, "pa_threaded_mainloop_lock") &&
            sym(mainloop_unlock, "pa_threaded_mainloop_unlock") &&
            sym(mainloop_wait, "pa_threaded_mainloop_wait") &&
            sym(mainloop_signal, "pa_threaded_mainloop_signal") &&
            sym(mainloop_get_api, "pa_threaded_mainloop_get_api") &&
            sym(proplist_new, "pa_proplist_new") &&
            sym(proplist_free, "pa_proplist_free") &&
            sym(proplist_sets, "pa_proplist_sets") &&
            sym(context_new_with_proplist, "pa_context_new_with_proplist") &&
            sym(context_unref, "pa_context_unref") &&
            sym(context_connect, "pa_context_connect") &&
            sym(context_disconnect, "pa_context_disconnect") &&
            sym(context_get_state, "pa_context_get_state") &&
            sym(context_set_state_callback, "pa_context_set_state_callback") &&
            sym(context_errno, "pa_context_errno") &&
            sym(strerror_fn, "pa_strerror") &&
            sym(stream_new_with_proplist, "pa_stream_new_with_proplist") &&
            sym(stream_unref, "pa_stream_unref") &&
            sym(stream_disconnect, "pa_stream_disconnect") &&
            sym(stream_get_state, "pa_stream_get_state") &&
            sym(stream_set_state_callback, "pa_stream_set_state_callback") &&
            sym(stream_set_write_callback, "pa_stream_set_write_callback") &&
            sym(stream_connect_playback, "pa_stream_connect_playback") &&
            sym(stream_writable_size, "pa_stream_writable_size") &&
            sym(stream_write, "pa_stream_write") &&
            sym(stream_cork, "pa_stream_cork") &&
            sym(stream_flush, "pa_stream_flush") &&
            sym(stream_drain, "pa_stream_drain") &&
            sym(stream_get_latency, "pa_stream_get_latency") &&
            sym(stream_get_buffer_attr, "pa_stream_get_buffer_attr") &&
            sym(stream_get_device_name, "pa_stream_get_device_name") &&
            sym(operation_get_state, "pa_operation_get_state") &&
            sym(operation_unref, "pa_operation_unref");
        if (!ok) {
            dlclose(handle);
            handle = nullptr;
            return false;
        }
        return true;
    }
};

PulseApi g_pulse;
std::mutex g_shared_mutex;
std::condition_variable g_shared_cv;
int g_shared_active_ops = 0;

struct SharedPulseState {
    pa_threaded_mainloop* mainloop = nullptr;
    pa_context* context = nullptr;
    pa_stream* stream = nullptr;
    uint32_t sample_rate = 0;
    uint32_t frame_bytes = 0;
    uint64_t written_frames = 0;
    uint64_t last_played = 0;
    bool paused = false;
    bool closing = false;
    std::string device_name;
    std::string last_error;
};

SharedPulseState g_shared;

void pulse_context_state_cb(pa_context*, void* userdata) {
    auto* ml = static_cast<pa_threaded_mainloop*>(userdata);
    if (ml != nullptr) g_pulse.mainloop_signal(ml, 0);
}

void pulse_stream_state_cb(pa_stream*, void* userdata) {
    auto* ml = static_cast<pa_threaded_mainloop*>(userdata);
    if (ml != nullptr) g_pulse.mainloop_signal(ml, 0);
}

void pulse_stream_write_cb(pa_stream*, size_t, void* userdata) {
    auto* ml = static_cast<pa_threaded_mainloop*>(userdata);
    if (ml != nullptr) g_pulse.mainloop_signal(ml, 0);
}

void pulse_stream_success_cb(pa_stream*, int, void* userdata) {
    auto* ml = static_cast<pa_threaded_mainloop*>(userdata);
    if (ml != nullptr) g_pulse.mainloop_signal(ml, 0);
}

void wait_pulse_operation_locked(pa_threaded_mainloop* ml, pa_stream* stream, pa_operation* op) {
    if (op == nullptr) return;
    while (g_pulse.operation_get_state(op) == kPaOperationRunning &&
           !g_shared.closing &&
           g_pulse.stream_get_state(stream) == kPaStreamReady) {
        g_pulse.mainloop_wait(ml);
    }
    g_pulse.operation_unref(op);
}

void close_shared_locked(std::unique_lock<std::mutex>& guard) {
    pa_threaded_mainloop* ml = g_shared.mainloop;
    g_shared.closing = true;
    if (ml != nullptr) {
        guard.unlock();
        g_pulse.mainloop_lock(ml);
        g_pulse.mainloop_signal(ml, 0);
        g_pulse.mainloop_unlock(ml);
        guard.lock();
    }
    g_shared_cv.wait(guard, [] { return g_shared_active_ops == 0; });

    ml = g_shared.mainloop;
    pa_context* ctx = g_shared.context;
    pa_stream* stm = g_shared.stream;
    g_shared.stream = nullptr;
    g_shared.context = nullptr;
    g_shared.mainloop = nullptr;
    g_shared.sample_rate = 0;
    g_shared.frame_bytes = 0;
    g_shared.written_frames = 0;
    g_shared.last_played = 0;
    g_shared.paused = false;
    g_shared.closing = false;
    g_shared.device_name.clear();

    if (ml != nullptr) {
        g_pulse.mainloop_lock(ml);
        if (stm != nullptr) {
            g_pulse.stream_set_state_callback(stm, nullptr, nullptr);
            g_pulse.stream_set_write_callback(stm, nullptr, nullptr);
            g_pulse.stream_disconnect(stm);
            g_pulse.stream_unref(stm);
        }
        if (ctx != nullptr) {
            g_pulse.context_set_state_callback(ctx, nullptr, nullptr);
            g_pulse.context_disconnect(ctx);
            g_pulse.context_unref(ctx);
        }
        g_pulse.mainloop_unlock(ml);
        g_pulse.mainloop_stop(ml);
        g_pulse.mainloop_free(ml);
    }
}

uint64_t shared_played_frames_locked(pa_threaded_mainloop* ml, pa_stream* stm) {
    if (stm == nullptr || ml == nullptr || g_shared.sample_rate == 0) return g_shared.last_played;
    uint64_t lat_usec = 0;
    int neg = 0;
    if (g_pulse.stream_get_latency(stm, &lat_usec, &neg) == 0) {
        const uint64_t buffered = neg != 0
            ? 0ULL
            : (lat_usec * static_cast<uint64_t>(g_shared.sample_rate)) / 1000000ULL;
        const uint64_t clamped = std::min<uint64_t>(buffered, g_shared.written_frames);
        const uint64_t played = g_shared.written_frames - clamped;
        if (played > g_shared.last_played) g_shared.last_played = played;
    }
    return g_shared.last_played;
}

}  // namespace

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_music_bitchord_desktop_DesktopLinuxAudio_nativeAvailable(JNIEnv*, jclass) {
    std::lock_guard<std::mutex> guard(g_mutex);
    return g_alsa.init() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jobjectArray JNICALL
Java_com_music_bitchord_desktop_DesktopLinuxAudio_nativeDevices(JNIEnv* env, jclass) {
    std::vector<std::string> items;
    {
        std::lock_guard<std::mutex> guard(g_mutex);
        if (g_alsa.init()) {
            snd_ctl_card_info_t* card_info = nullptr;
            snd_pcm_info_t* pcm_info = nullptr;
            g_alsa.ctl_card_info_malloc(&card_info);
            g_alsa.pcm_info_malloc(&pcm_info);

            int card = -1;
            while (g_alsa.card_next(&card) == 0 && card >= 0) {
                const std::string ctl_name = "hw:" + std::to_string(card);
                snd_ctl_t* ctl = nullptr;
                if (g_alsa.ctl_open(&ctl, ctl_name.c_str(), 0) < 0 || ctl == nullptr) continue;

                std::string card_name = "Card " + std::to_string(card);
                if (card_info != nullptr && g_alsa.ctl_card_info(ctl, card_info) == 0) {
                    if (const char* name = g_alsa.ctl_card_info_get_name(card_info)) {
                        if (name[0] != '\0') card_name = name;
                    }
                }

                int dev = -1;
                while (g_alsa.ctl_pcm_next_device(ctl, &dev) == 0 && dev >= 0) {
                    if (pcm_info == nullptr) continue;
                    g_alsa.pcm_info_set_device(pcm_info, static_cast<unsigned int>(dev));
                    g_alsa.pcm_info_set_subdevice(pcm_info, 0);
                    g_alsa.pcm_info_set_stream(pcm_info, kStreamPlayback);
                    if (g_alsa.ctl_pcm_info(ctl, pcm_info) < 0) continue;

                    const char* dev_name = g_alsa.pcm_info_get_name(pcm_info);
                    const std::string hw_id = "hw:" + std::to_string(card) + "," + std::to_string(dev);
                    const std::string label = (dev_name != nullptr && dev_name[0] != '\0')
                        ? (card_name + " — " + dev_name)
                        : card_name;
                    items.push_back(hw_id);
                    items.push_back(label);
                }
                g_alsa.ctl_close(ctl);
            }

            if (pcm_info != nullptr) g_alsa.pcm_info_free(pcm_info);
            if (card_info != nullptr) g_alsa.ctl_card_info_free(card_info);
        }
    }
    jclass str_cls = env->FindClass("java/lang/String");
    jobjectArray result = env->NewObjectArray(static_cast<jsize>(items.size()), str_cls, nullptr);
    for (size_t i = 0; i < items.size(); ++i) {
        jstring s = env->NewStringUTF(items[i].c_str());
        env->SetObjectArrayElement(result, static_cast<jsize>(i), s);
        env->DeleteLocalRef(s);
    }
    return result;
}

JNIEXPORT jintArray JNICALL
Java_com_music_bitchord_desktop_DesktopLinuxAudio_nativeProbeSupportedRates(
    JNIEnv* env,
    jclass,
    jstring hw_device,
    jint channels,
    jintArray candidate_rates) {
    std::lock_guard<std::mutex> guard(g_mutex);
    std::vector<jint> supported;
    if (!g_alsa.init()) return env->NewIntArray(0);

    const char* raw_dev = env->GetStringUTFChars(hw_device, nullptr);
    std::string dev_id = raw_dev ? raw_dev : "";
    if (raw_dev) env->ReleaseStringUTFChars(hw_device, raw_dev);

    jsize len = env->GetArrayLength(candidate_rates);
    jint* rates = env->GetIntArrayElements(candidate_rates, nullptr);

    snd_pcm_t* pcm = nullptr;
    int err = g_alsa.pcm_open(&pcm, dev_id.c_str(), kStreamPlayback, 0);
    if (err >= 0 && pcm != nullptr) {
        snd_pcm_hw_params_t* params = nullptr;
        g_alsa.hw_params_malloc(&params);
        if (params != nullptr && g_alsa.hw_params_any(pcm, params) >= 0) {
            g_alsa.hw_params_set_rate_resample(pcm, params, 0);
            if (g_alsa.hw_params_set_access(pcm, params, kAccessRwInterleaved) >= 0 &&
                g_alsa.hw_params_set_channels(pcm, params, static_cast<unsigned int>(channels)) >= 0) {
                for (jsize i = 0; i < len; ++i) {
                    if (rates[i] > 0 &&
                        g_alsa.hw_params_test_rate(pcm, params, static_cast<unsigned int>(rates[i]), 0) == 0) {
                        supported.push_back(rates[i]);
                    }
                }
            }
        }
        if (params != nullptr) g_alsa.hw_params_free(params);
        g_alsa.pcm_close(pcm);
    }
    if (rates != nullptr) env->ReleaseIntArrayElements(candidate_rates, rates, JNI_ABORT);

    jintArray out = env->NewIntArray(static_cast<jsize>(supported.size()));
    if (!supported.empty()) env->SetIntArrayRegion(out, 0, static_cast<jsize>(supported.size()), supported.data());
    return out;
}

JNIEXPORT jboolean JNICALL
Java_com_music_bitchord_desktop_DesktopLinuxAudio_nativeApplyAudioThreadPriority(
    JNIEnv*,
    jclass,
    jboolean realtime) {
    const pid_t tid = static_cast<pid_t>(syscall(SYS_gettid));
    if (realtime != JNI_TRUE) {
        struct sched_param normal_param{};
        normal_param.sched_priority = 0;
        pthread_setschedparam(pthread_self(), SCHED_OTHER, &normal_param);
        setpriority(PRIO_PROCESS, static_cast<id_t>(tid), 0);
        return JNI_TRUE;
    }

    const int max_rr = sched_get_priority_max(SCHED_RR);
    const int min_rr = sched_get_priority_min(SCHED_RR);
    if (max_rr >= min_rr && max_rr > 0) {
        struct sched_param rt_param{};
        rt_param.sched_priority = std::clamp(20, min_rr, max_rr);
        if (pthread_setschedparam(pthread_self(), SCHED_RR, &rt_param) == 0) {
            return JNI_TRUE;
        }
    }
    return setpriority(PRIO_PROCESS, static_cast<id_t>(tid), -10) == 0 ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jintArray JNICALL
Java_com_music_bitchord_desktop_DesktopLinuxAudio_nativeOpen(
    JNIEnv* env,
    jclass,
    jstring hw_device,
    jstring friendly_name,
    jint sample_rate,
    jint channels,
    jint valid_bits,
    jint container_bits,
    jboolean try_msb_s32_for_24,
    jint buffer_ms) {
    std::lock_guard<std::mutex> guard(g_mutex);
    close_locked();
    g_last_error.clear();

    if (!g_alsa.init()) {
        g_last_error = "libasound.so.2 is unavailable";
        return env->NewIntArray(0);
    }

    const char* raw_dev = env->GetStringUTFChars(hw_device, nullptr);
    std::string dev_id = raw_dev ? raw_dev : "";
    if (raw_dev) env->ReleaseStringUTFChars(hw_device, raw_dev);

    const char* raw_name = env->GetStringUTFChars(friendly_name, nullptr);
    std::string name = raw_name ? raw_name : dev_id;
    if (raw_name) env->ReleaseStringUTFChars(friendly_name, raw_name);

    const int alsa_fmt = (try_msb_s32_for_24 == JNI_TRUE && valid_bits == 24 && container_bits == 32)
        ? kFormatS32Le
        : format_for_bits(valid_bits, container_bits);
    if (alsa_fmt < 0) {
        g_last_error = "Unsupported PCM bit configuration";
        return env->NewIntArray(0);
    }

    snd_pcm_t* pcm = nullptr;
    int err = g_alsa.pcm_open(&pcm, dev_id.c_str(), kStreamPlayback, 0);
    if (err < 0 || pcm == nullptr) {
        set_error(err == -EBUSY ? "ALSA device busy" : "ALSA open failed", err);
        return env->NewIntArray(0);
    }

    snd_pcm_hw_params_t* params = nullptr;
    g_alsa.hw_params_malloc(&params);
    if (params == nullptr) {
        g_alsa.pcm_close(pcm);
        g_last_error = "Out of memory allocating ALSA hw_params";
        return env->NewIntArray(0);
    }

    bool configured = false;
    snd_pcm_uframes_t buffer_frames = 0;
    int can_pause = 0;

    do {
        err = g_alsa.hw_params_any(pcm, params);
        if (err < 0) { set_error("ALSA hw_params_any", err); break; }

        // Bit-perfect invariant: never permit ALSA plugin/software resampling on the direct path.
        err = g_alsa.hw_params_set_rate_resample(pcm, params, 0);
        if (err < 0) { set_error("ALSA disable resample", err); break; }

        err = g_alsa.hw_params_set_access(pcm, params, kAccessRwInterleaved);
        if (err < 0) { set_error("ALSA set_access", err); break; }

        err = g_alsa.hw_params_set_format(pcm, params, alsa_fmt);
        if (err < 0) { set_error("ALSA set_format", err); break; }

        err = g_alsa.hw_params_set_channels(pcm, params, static_cast<unsigned int>(channels));
        if (err < 0) { set_error("ALSA set_channels", err); break; }

        err = g_alsa.hw_params_set_rate(pcm, params, static_cast<unsigned int>(sample_rate), 0);
        if (err < 0) { set_error("ALSA set_rate", err); break; }

        const unsigned int clamped_ms = static_cast<unsigned int>(std::clamp(static_cast<int>(buffer_ms), 50, 250));
        unsigned int buffer_us = clamped_ms * 1000u;
        unsigned int period_us = std::clamp(buffer_us / 4u, 10000u, 40000u);
        int dir = 0;
        g_alsa.hw_params_set_buffer_time_near(pcm, params, &buffer_us, &dir);
        dir = 0;
        g_alsa.hw_params_set_period_time_near(pcm, params, &period_us, &dir);

        err = g_alsa.hw_params(pcm, params);
        if (err < 0) { set_error("ALSA apply hw_params", err); break; }

        g_alsa.hw_params_get_buffer_size(params, &buffer_frames);
        snd_pcm_uframes_t period_frames = std::max<snd_pcm_uframes_t>(1, buffer_frames / 4);
        if (g_alsa.sw_params_ready) {
            int period_dir = 0;
            g_alsa.hw_params_get_period_size(params, &period_frames, &period_dir);
            snd_pcm_sw_params_t* sw = nullptr;
            if (g_alsa.sw_params_malloc(&sw) == 0 && sw != nullptr) {
                if (g_alsa.sw_params_current(pcm, sw) == 0 && buffer_frames > 0) {
                    const snd_pcm_uframes_t half_buf = std::max<snd_pcm_uframes_t>(period_frames, buffer_frames / 2);
                    const snd_pcm_uframes_t max_thresh =
                        buffer_frames > period_frames ? (buffer_frames - period_frames) : buffer_frames;
                    const snd_pcm_uframes_t start_thresh = std::min(half_buf, max_thresh);
                    g_alsa.sw_params_set_start_threshold(pcm, sw, std::max<snd_pcm_uframes_t>(1, start_thresh));
                    g_alsa.sw_params_set_avail_min(pcm, sw, std::max<snd_pcm_uframes_t>(1, period_frames));
                    g_alsa.sw_params(pcm, sw);
                }
                g_alsa.sw_params_free(sw);
            }
        }
        can_pause = g_alsa.hw_params_can_pause(params) == 1 ? 1 : 0;
        err = g_alsa.pcm_prepare(pcm);
        if (err < 0) { set_error("ALSA prepare", err); break; }

        configured = true;
    } while (false);

    g_alsa.hw_params_free(params);
    if (!configured) {
        g_alsa.pcm_close(pcm);
        return env->NewIntArray(0);
    }

    g_xrun_count.store(0);

    g_pcm = pcm;
    g_rate = sample_rate;
    g_channels = channels;
    g_container_bytes = container_bits / 8;
    g_valid_bits = valid_bits;
    g_alsa_format = alsa_fmt;
    g_can_pause = can_pause != 0;
    g_paused = false;
    g_buffer_frames = buffer_frames;
    g_written_frames = 0;
    g_last_played = 0;
    g_device_id = dev_id;
    g_device_name = name;
    open_mixer_for_device(dev_id);

    const jint result[3] = {
        static_cast<jint>(buffer_frames * static_cast<snd_pcm_uframes_t>(channels) * static_cast<snd_pcm_uframes_t>(g_container_bytes)),
        static_cast<jint>(alsa_fmt == kFormatS32Le ? 1 : 0),  // 1 when 24-bit is MSB-aligned in 32-bit S32_LE
        static_cast<jint>(buffer_frames),
    };
    jintArray out = env->NewIntArray(3);
    env->SetIntArrayRegion(out, 0, 3, result);
    return out;
}

JNIEXPORT jint JNICALL
Java_com_music_bitchord_desktop_DesktopLinuxAudio_nativeWritePcm(
    JNIEnv* env,
    jclass,
    jbyteArray bytes,
    jint length) {
    if (bytes == nullptr || length <= 0) return 0;
    std::lock_guard<std::mutex> guard(g_mutex);
    if (g_pcm == nullptr || g_channels <= 0 || g_container_bytes <= 0) return -1;

    const jsize available = env->GetArrayLength(bytes);
    const jint safe_len = std::min(length, available);
    const int frame_bytes = g_channels * g_container_bytes;
    if (frame_bytes <= 0) return -1;

    jboolean copied = JNI_FALSE;
    jbyte* raw = env->GetByteArrayElements(bytes, &copied);
    if (raw == nullptr) return -1;

    const snd_pcm_uframes_t total_frames = static_cast<snd_pcm_uframes_t>(safe_len / frame_bytes);
    snd_pcm_uframes_t offset_frames = 0;
    int write_error = 0;

    while (offset_frames < total_frames) {
        const void* ptr = raw + (offset_frames * static_cast<snd_pcm_uframes_t>(frame_bytes));
        const snd_pcm_uframes_t remaining = total_frames - offset_frames;
        snd_pcm_sframes_t written = g_alsa.pcm_writei(g_pcm, ptr, remaining);
        if (written < 0) {
            if (written == -EAGAIN) {
                usleep(1000);
                continue;
            }
            const int rec = g_alsa.pcm_recover(g_pcm, static_cast<int>(written), 1);
            if (rec < 0) {
                set_error("ALSA write", static_cast<int>(written));
                write_error = rec;
                break;
            }
            g_xrun_count.fetch_add(1);
            continue;
        }
        offset_frames += static_cast<snd_pcm_uframes_t>(written);
        g_written_frames += static_cast<uint64_t>(written);
    }

    env->ReleaseByteArrayElements(bytes, raw, JNI_ABORT);
    if (write_error < 0 && offset_frames == 0) return -1;
    return static_cast<jint>(offset_frames * static_cast<snd_pcm_uframes_t>(frame_bytes));
}

JNIEXPORT jlong JNICALL
Java_com_music_bitchord_desktop_DesktopLinuxAudio_nativeFramesPlayed(JNIEnv*, jclass) {
    std::lock_guard<std::mutex> guard(g_mutex);
    return static_cast<jlong>(played_frames_locked());
}

JNIEXPORT jlong JNICALL
Java_com_music_bitchord_desktop_DesktopLinuxAudio_nativeConsumeXrunCount(JNIEnv*, jclass) {
    return static_cast<jlong>(g_xrun_count.exchange(0));
}

JNIEXPORT void JNICALL
Java_com_music_bitchord_desktop_DesktopLinuxAudio_nativePause(JNIEnv*, jclass) {
    std::lock_guard<std::mutex> guard(g_mutex);
    if (g_pcm == nullptr || g_paused) return;
    if (g_can_pause && g_alsa.pcm_pause(g_pcm, 1) == 0) {
        g_paused = true;
    } else {
        g_alsa.pcm_drop(g_pcm);
        g_alsa.pcm_prepare(g_pcm);
        g_written_frames = g_last_played;
        g_paused = true;
    }
}

JNIEXPORT void JNICALL
Java_com_music_bitchord_desktop_DesktopLinuxAudio_nativeResume(JNIEnv*, jclass) {
    std::lock_guard<std::mutex> guard(g_mutex);
    if (g_pcm == nullptr || !g_paused) return;
    if (g_can_pause) {
        if (g_alsa.pcm_pause(g_pcm, 0) < 0) g_alsa.pcm_prepare(g_pcm);
    }
    g_paused = false;
}

JNIEXPORT void JNICALL
Java_com_music_bitchord_desktop_DesktopLinuxAudio_nativeFlush(JNIEnv*, jclass) {
    std::lock_guard<std::mutex> guard(g_mutex);
    if (g_pcm == nullptr) return;
    g_alsa.pcm_drop(g_pcm);
    g_alsa.pcm_prepare(g_pcm);
    g_last_played = played_frames_locked();
    g_written_frames = g_last_played;
    g_paused = false;
}

JNIEXPORT void JNICALL
Java_com_music_bitchord_desktop_DesktopLinuxAudio_nativeDrain(JNIEnv*, jclass) {
    std::lock_guard<std::mutex> guard(g_mutex);
    if (g_pcm != nullptr) g_alsa.pcm_drain(g_pcm);
}

JNIEXPORT void JNICALL
Java_com_music_bitchord_desktop_DesktopLinuxAudio_nativeClose(JNIEnv*, jclass) {
    std::lock_guard<std::mutex> guard(g_mutex);
    close_locked();
}

JNIEXPORT jstring JNICALL
Java_com_music_bitchord_desktop_DesktopLinuxAudio_nativeLastError(JNIEnv* env, jclass) {
    std::lock_guard<std::mutex> guard(g_mutex);
    return env->NewStringUTF(g_last_error.c_str());
}

JNIEXPORT jstring JNICALL
Java_com_music_bitchord_desktop_DesktopLinuxAudio_nativeHardwareVolumeName(JNIEnv* env, jclass) {
    std::lock_guard<std::mutex> mix_guard(g_mixer_mutex);
    return env->NewStringUTF(g_mixer_name.c_str());
}

JNIEXPORT jdoubleArray JNICALL
Java_com_music_bitchord_desktop_DesktopLinuxAudio_nativeHardwareVolumeRange(JNIEnv* env, jclass) {
    std::lock_guard<std::mutex> mix_guard(g_mixer_mutex);
    if (!g_alsa.mixer_ready || g_mixer_elem == nullptr || g_mixer_max_db <= g_mixer_min_db) {
        return env->NewDoubleArray(0);
    }
    long cur_hdb = 0;
    if (g_alsa.mixer_selem_get_playback_dB(g_mixer_elem, 0, &cur_hdb) != 0) {
        return env->NewDoubleArray(0);
    }
    int sw = 1;
    if (g_mixer_has_switch) {
        g_alsa.mixer_selem_get_playback_switch(g_mixer_elem, 0, &sw);
    }
    const jdouble values[4] = {
        g_mixer_min_db,
        g_mixer_max_db,
        static_cast<double>(cur_hdb) / 100.0,
        sw == 0 ? 1.0 : 0.0,
    };
    jdoubleArray out = env->NewDoubleArray(4);
    env->SetDoubleArrayRegion(out, 0, 4, values);
    return out;
}

JNIEXPORT jdouble JNICALL
Java_com_music_bitchord_desktop_DesktopLinuxAudio_nativeSetHardwareVolumeDb(
    JNIEnv*,
    jclass,
    jdouble db,
    jboolean mute) {
    std::lock_guard<std::mutex> mix_guard(g_mixer_mutex);
    if (!g_alsa.mixer_ready || g_mixer_elem == nullptr) {
        return std::numeric_limits<double>::quiet_NaN();
    }
    return static_cast<jdouble>(apply_mixer_db(
        g_mixer_elem,
        g_mixer_min_db,
        g_mixer_max_db,
        g_mixer_has_switch,
        static_cast<double>(db),
        mute == JNI_TRUE));
}

JNIEXPORT jdouble JNICALL
Java_com_music_bitchord_desktop_DesktopLinuxAudio_nativeEnsureHardwareUnityDb(
    JNIEnv* env,
    jclass,
    jstring hw_device) {
    if (!g_alsa.init()) {
        return std::numeric_limits<double>::quiet_NaN();
    }
    const char* raw_dev = env->GetStringUTFChars(hw_device, nullptr);
    std::string dev_id = raw_dev ? raw_dev : "";
    if (raw_dev) env->ReleaseStringUTFChars(hw_device, raw_dev);

    std::lock_guard<std::mutex> mix_guard(g_mixer_mutex);
    SelectedMixer selected;
    if (!open_best_mixer_elem(dev_id, &selected)) {
        return std::numeric_limits<double>::quiet_NaN();
    }
    const double unity_db = std::clamp(0.0, selected.min_db, selected.max_db);
    const double settled = apply_mixer_db(
        selected.elem,
        selected.min_db,
        selected.max_db,
        selected.has_switch,
        unity_db,
        false);
    g_alsa.mixer_close(selected.mixer);
    return static_cast<jdouble>(settled);
}

JNIEXPORT jboolean JNICALL
Java_com_music_bitchord_desktop_DesktopLinuxAudio_nativeSharedAvailable(JNIEnv*, jclass) {
    return g_pulse.init() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_music_bitchord_desktop_DesktopLinuxAudio_nativeSharedOpen(
    JNIEnv* env,
    jclass,
    jstring sink_name,
    jint sample_rate,
    jint channels,
    jint bytes_per_sample,
    jboolean is_float,
    jint buffer_ms) {
    if (!g_pulse.init()) {
        std::unique_lock<std::mutex> guard(g_shared_mutex);
        g_shared.last_error = "libpulse.so.0 is unavailable";
        return 0;
    }
    if (sample_rate <= 0 || channels <= 0) {
        std::unique_lock<std::mutex> guard(g_shared_mutex);
        g_shared.last_error = "invalid shared PulseAudio stream parameters";
        return 0;
    }

    int32_t pa_format = -1;
    if (is_float == JNI_TRUE && bytes_per_sample == 4) {
        pa_format = kPaSampleFloat32Le;
    } else if (bytes_per_sample == 4) {
        pa_format = kPaSampleS32Le;
    } else if (bytes_per_sample == 2) {
        pa_format = kPaSampleS16Le;
    }
    if (pa_format < 0) {
        std::unique_lock<std::mutex> guard(g_shared_mutex);
        g_shared.last_error = "unsupported shared PulseAudio sample format";
        return 0;
    }

    std::string target_sink;
    if (sink_name != nullptr) {
        const char* raw_sink = env->GetStringUTFChars(sink_name, nullptr);
        if (raw_sink != nullptr) {
            target_sink = raw_sink;
            env->ReleaseStringUTFChars(sink_name, raw_sink);
        }
    }

    std::unique_lock<std::mutex> guard(g_shared_mutex);
    close_shared_locked(guard);
    g_shared.last_error.clear();

    pa_threaded_mainloop* ml = g_pulse.mainloop_new();
    if (ml == nullptr) {
        g_shared.last_error = "pa_threaded_mainloop_new failed";
        return 0;
    }

    pa_proplist* ctx_props = g_pulse.proplist_new();
    if (ctx_props != nullptr) {
        g_pulse.proplist_sets(ctx_props, "application.name", "BitChord");
        g_pulse.proplist_sets(ctx_props, "media.role", "music");
    }
    pa_context* ctx = g_pulse.context_new_with_proplist(g_pulse.mainloop_get_api(ml), "BitChord", ctx_props);
    if (ctx_props != nullptr) g_pulse.proplist_free(ctx_props);
    if (ctx == nullptr) {
        g_pulse.mainloop_free(ml);
        g_shared.last_error = "pa_context_new_with_proplist failed";
        return 0;
    }

    g_pulse.context_set_state_callback(ctx, pulse_context_state_cb, ml);
    if (g_pulse.context_connect(ctx, nullptr, 0U, nullptr) < 0) {
        const int err = g_pulse.context_errno(ctx);
        const char* msg = err != 0 ? g_pulse.strerror_fn(err) : nullptr;
        g_shared.last_error = msg ? msg : "pa_context_connect failed";
        g_pulse.context_set_state_callback(ctx, nullptr, nullptr);
        g_pulse.context_unref(ctx);
        g_pulse.mainloop_free(ml);
        return 0;
    }

    if (g_pulse.mainloop_start(ml) < 0) {
        g_pulse.context_set_state_callback(ctx, nullptr, nullptr);
        g_pulse.context_disconnect(ctx);
        g_pulse.context_unref(ctx);
        g_pulse.mainloop_free(ml);
        g_shared.last_error = "pa_threaded_mainloop_start failed";
        return 0;
    }

    g_pulse.mainloop_lock(ml);
    while (true) {
        const int state = g_pulse.context_get_state(ctx);
        if (state == kPaContextReady) break;
        if (state == kPaContextFailed || state == kPaContextTerminated) {
            const int err = g_pulse.context_errno(ctx);
            const char* msg = err != 0 ? g_pulse.strerror_fn(err) : nullptr;
            g_shared.last_error = msg ? msg : "PulseAudio/PipeWire server unavailable";
            g_pulse.context_set_state_callback(ctx, nullptr, nullptr);
            g_pulse.context_disconnect(ctx);
            g_pulse.context_unref(ctx);
            g_pulse.mainloop_unlock(ml);
            g_pulse.mainloop_stop(ml);
            g_pulse.mainloop_free(ml);
            return 0;
        }
        g_pulse.mainloop_wait(ml);
    }

    PaSampleSpec ss{};
    ss.format = pa_format;
    ss.rate = static_cast<uint32_t>(sample_rate);
    ss.channels = static_cast<uint8_t>(channels);

    const uint32_t frame_bytes = static_cast<uint32_t>(channels * bytes_per_sample);
    const int clamped_ms = std::clamp(static_cast<int>(buffer_ms), 40, 500);
    uint64_t target_bytes_raw =
        (static_cast<uint64_t>(sample_rate) * frame_bytes * static_cast<uint64_t>(clamped_ms)) / 1000ULL;
    target_bytes_raw = std::max<uint64_t>(target_bytes_raw, frame_bytes * 64ULL);
    target_bytes_raw -= target_bytes_raw % frame_bytes;
    const uint32_t target_bytes = static_cast<uint32_t>(
        std::min<uint64_t>(target_bytes_raw, static_cast<uint64_t>(1024U * 1024U)));

    uint32_t minreq = std::max<uint32_t>(frame_bytes * 16U, (target_bytes / 4U) - ((target_bytes / 4U) % frame_bytes));
    uint32_t prebuf = minreq;

    PaBufferAttr attr{};
    attr.maxlength = target_bytes * 2U;
    attr.tlength = target_bytes;
    attr.prebuf = prebuf;
    attr.minreq = minreq;
    attr.fragsize = kPaInvalidIndex;

    pa_proplist* stm_props = g_pulse.proplist_new();
    if (stm_props != nullptr) {
        g_pulse.proplist_sets(stm_props, "media.role", "music");
    }
    pa_stream* stm = g_pulse.stream_new_with_proplist(ctx, "Playback", &ss, nullptr, stm_props);
    if (stm_props != nullptr) g_pulse.proplist_free(stm_props);
    if (stm == nullptr) {
        const int err = g_pulse.context_errno(ctx);
        const char* msg = err != 0 ? g_pulse.strerror_fn(err) : nullptr;
        g_shared.last_error = msg ? msg : "pa_stream_new_with_proplist failed";
        g_pulse.context_set_state_callback(ctx, nullptr, nullptr);
        g_pulse.context_disconnect(ctx);
        g_pulse.context_unref(ctx);
        g_pulse.mainloop_unlock(ml);
        g_pulse.mainloop_stop(ml);
        g_pulse.mainloop_free(ml);
        return 0;
    }

    g_pulse.stream_set_state_callback(stm, pulse_stream_state_cb, ml);
    g_pulse.stream_set_write_callback(stm, pulse_stream_write_cb, ml);

    const char* sink_arg = target_sink.empty() ? nullptr : target_sink.c_str();
    const uint32_t flags = kPaStreamInterpolateTiming | kPaStreamAutoTimingUpdate | kPaStreamAdjustLatency;
    if (g_pulse.stream_connect_playback(stm, sink_arg, &attr, flags, nullptr, nullptr) < 0) {
        const int err = g_pulse.context_errno(ctx);
        const char* msg = err != 0 ? g_pulse.strerror_fn(err) : nullptr;
        g_shared.last_error = msg ? msg : "pa_stream_connect_playback failed";
        g_pulse.stream_set_state_callback(stm, nullptr, nullptr);
        g_pulse.stream_set_write_callback(stm, nullptr, nullptr);
        g_pulse.stream_unref(stm);
        g_pulse.context_set_state_callback(ctx, nullptr, nullptr);
        g_pulse.context_disconnect(ctx);
        g_pulse.context_unref(ctx);
        g_pulse.mainloop_unlock(ml);
        g_pulse.mainloop_stop(ml);
        g_pulse.mainloop_free(ml);
        return 0;
    }

    while (true) {
        const int s_state = g_pulse.stream_get_state(stm);
        if (s_state == kPaStreamReady) break;
        if (s_state == kPaStreamFailed || s_state == kPaStreamTerminated) {
            const int err = g_pulse.context_errno(ctx);
            const char* msg = err != 0 ? g_pulse.strerror_fn(err) : nullptr;
            g_shared.last_error = msg ? msg : "PulseAudio/PipeWire stream failed to connect";
            g_pulse.stream_set_state_callback(stm, nullptr, nullptr);
            g_pulse.stream_set_write_callback(stm, nullptr, nullptr);
            g_pulse.stream_disconnect(stm);
            g_pulse.stream_unref(stm);
            g_pulse.context_set_state_callback(ctx, nullptr, nullptr);
            g_pulse.context_disconnect(ctx);
            g_pulse.context_unref(ctx);
            g_pulse.mainloop_unlock(ml);
            g_pulse.mainloop_stop(ml);
            g_pulse.mainloop_free(ml);
            return 0;
        }
        g_pulse.mainloop_wait(ml);
    }

    const PaBufferAttr* negotiated = g_pulse.stream_get_buffer_attr(stm);
    const uint32_t active_buf_bytes =
        (negotiated != nullptr && negotiated->tlength > 0 && negotiated->tlength != kPaInvalidIndex)
            ? negotiated->tlength
            : target_bytes;
    const char* resolved_dev = g_pulse.stream_get_device_name(stm);
    std::string active_dev_name = resolved_dev ? resolved_dev : target_sink;
    g_pulse.mainloop_unlock(ml);

    g_shared.mainloop = ml;
    g_shared.context = ctx;
    g_shared.stream = stm;
    g_shared.sample_rate = static_cast<uint32_t>(sample_rate);
    g_shared.frame_bytes = frame_bytes;
    g_shared.written_frames = 0;
    g_shared.last_played = 0;
    g_shared.paused = false;
    g_shared.closing = false;
    g_shared.device_name = std::move(active_dev_name);

    return static_cast<jint>(active_buf_bytes);
}

JNIEXPORT jint JNICALL
Java_com_music_bitchord_desktop_DesktopLinuxAudio_nativeSharedWrite(
    JNIEnv* env,
    jclass,
    jbyteArray bytes,
    jint length) {
    if (bytes == nullptr || length <= 0) return 0;

    pa_threaded_mainloop* ml = nullptr;
    pa_stream* stm = nullptr;
    uint32_t frame_bytes = 0;
    {
        std::unique_lock<std::mutex> guard(g_shared_mutex);
        if (g_shared.closing || g_shared.mainloop == nullptr || g_shared.stream == nullptr || g_shared.frame_bytes == 0) {
            return -1;
        }
        ml = g_shared.mainloop;
        stm = g_shared.stream;
        frame_bytes = g_shared.frame_bytes;
        g_shared_active_ops++;
    }

    const size_t total = static_cast<size_t>(length) - (static_cast<size_t>(length) % frame_bytes);
    if (total == 0) {
        std::unique_lock<std::mutex> guard(g_shared_mutex);
        g_shared_active_ops--;
        g_shared_cv.notify_all();
        return 0;
    }

    std::vector<uint8_t> buf(total);
    env->GetByteArrayRegion(bytes, 0, static_cast<jsize>(total), reinterpret_cast<jbyte*>(buf.data()));

    size_t offset = 0;
    int result = 0;
    g_pulse.mainloop_lock(ml);
    while (offset < total) {
        if (g_shared.closing || g_pulse.stream_get_state(stm) != kPaStreamReady) {
            if (offset == 0) result = -1;
            break;
        }
        const size_t writable = g_pulse.stream_writable_size(stm);
        if (writable == static_cast<size_t>(-1)) {
            if (offset == 0) result = -1;
            break;
        }
        const size_t remaining = total - offset;
        size_t chunk = std::min(writable, remaining);
        chunk -= chunk % frame_bytes;
        if (chunk == 0) {
            g_pulse.mainloop_wait(ml);
            continue;
        }
        if (g_pulse.stream_write(stm, buf.data() + offset, chunk, nullptr, 0, kPaSeekRelative) < 0) {
            if (offset == 0) result = -1;
            break;
        }
        offset += chunk;
        g_shared.written_frames += static_cast<uint64_t>(chunk / frame_bytes);
    }
    g_pulse.mainloop_unlock(ml);

    {
        std::unique_lock<std::mutex> guard(g_shared_mutex);
        g_shared_active_ops--;
        g_shared_cv.notify_all();
    }
    return result < 0 ? -1 : static_cast<jint>(offset);
}

JNIEXPORT jlong JNICALL
Java_com_music_bitchord_desktop_DesktopLinuxAudio_nativeSharedFramesPlayed(JNIEnv*, jclass) {
    std::unique_lock<std::mutex> guard(g_shared_mutex);
    if (g_shared.closing || g_shared.mainloop == nullptr || g_shared.stream == nullptr) {
        return static_cast<jlong>(g_shared.last_played);
    }
    pa_threaded_mainloop* ml = g_shared.mainloop;
    pa_stream* stm = g_shared.stream;
    g_shared_active_ops++;
    guard.unlock();

    g_pulse.mainloop_lock(ml);
    const uint64_t played = shared_played_frames_locked(ml, stm);
    g_pulse.mainloop_unlock(ml);

    guard.lock();
    g_shared_active_ops--;
    g_shared_cv.notify_all();
    return static_cast<jlong>(played);
}

JNIEXPORT void JNICALL
Java_com_music_bitchord_desktop_DesktopLinuxAudio_nativeSharedPause(JNIEnv*, jclass) {
    std::unique_lock<std::mutex> guard(g_shared_mutex);
    if (g_shared.closing || g_shared.mainloop == nullptr || g_shared.stream == nullptr) return;
    pa_threaded_mainloop* ml = g_shared.mainloop;
    pa_stream* stm = g_shared.stream;
    g_shared.paused = true;
    g_shared_active_ops++;
    guard.unlock();

    g_pulse.mainloop_lock(ml);
    pa_operation* op = g_pulse.stream_cork(stm, 1, pulse_stream_success_cb, ml);
    wait_pulse_operation_locked(ml, stm, op);
    g_pulse.mainloop_unlock(ml);

    guard.lock();
    g_shared_active_ops--;
    g_shared_cv.notify_all();
}

JNIEXPORT void JNICALL
Java_com_music_bitchord_desktop_DesktopLinuxAudio_nativeSharedResume(JNIEnv*, jclass) {
    std::unique_lock<std::mutex> guard(g_shared_mutex);
    if (g_shared.closing || g_shared.mainloop == nullptr || g_shared.stream == nullptr) return;
    pa_threaded_mainloop* ml = g_shared.mainloop;
    pa_stream* stm = g_shared.stream;
    g_shared.paused = false;
    g_shared_active_ops++;
    guard.unlock();

    g_pulse.mainloop_lock(ml);
    pa_operation* op = g_pulse.stream_cork(stm, 0, pulse_stream_success_cb, ml);
    wait_pulse_operation_locked(ml, stm, op);
    g_pulse.mainloop_unlock(ml);

    guard.lock();
    g_shared_active_ops--;
    g_shared_cv.notify_all();
}

JNIEXPORT void JNICALL
Java_com_music_bitchord_desktop_DesktopLinuxAudio_nativeSharedFlush(JNIEnv*, jclass) {
    std::unique_lock<std::mutex> guard(g_shared_mutex);
    if (g_shared.closing || g_shared.mainloop == nullptr || g_shared.stream == nullptr) return;
    pa_threaded_mainloop* ml = g_shared.mainloop;
    pa_stream* stm = g_shared.stream;
    g_shared_active_ops++;
    guard.unlock();

    g_pulse.mainloop_lock(ml);
    const uint64_t played = shared_played_frames_locked(ml, stm);
    pa_operation* op = g_pulse.stream_flush(stm, pulse_stream_success_cb, ml);
    wait_pulse_operation_locked(ml, stm, op);
    g_shared.written_frames = played;
    g_shared.last_played = played;
    g_pulse.mainloop_unlock(ml);

    guard.lock();
    g_shared_active_ops--;
    g_shared_cv.notify_all();
}

JNIEXPORT void JNICALL
Java_com_music_bitchord_desktop_DesktopLinuxAudio_nativeSharedDrain(JNIEnv*, jclass) {
    std::unique_lock<std::mutex> guard(g_shared_mutex);
    if (g_shared.closing || g_shared.paused || g_shared.mainloop == nullptr || g_shared.stream == nullptr) return;
    pa_threaded_mainloop* ml = g_shared.mainloop;
    pa_stream* stm = g_shared.stream;
    g_shared_active_ops++;
    guard.unlock();

    g_pulse.mainloop_lock(ml);
    pa_operation* op = g_pulse.stream_drain(stm, pulse_stream_success_cb, ml);
    wait_pulse_operation_locked(ml, stm, op);
    g_pulse.mainloop_unlock(ml);

    guard.lock();
    g_shared_active_ops--;
    g_shared_cv.notify_all();
}

JNIEXPORT void JNICALL
Java_com_music_bitchord_desktop_DesktopLinuxAudio_nativeSharedClose(JNIEnv*, jclass) {
    std::unique_lock<std::mutex> guard(g_shared_mutex);
    close_shared_locked(guard);
}

JNIEXPORT jstring JNICALL
Java_com_music_bitchord_desktop_DesktopLinuxAudio_nativeSharedDeviceName(JNIEnv* env, jclass) {
    std::unique_lock<std::mutex> guard(g_shared_mutex);
    return env->NewStringUTF(g_shared.device_name.c_str());
}

JNIEXPORT jstring JNICALL
Java_com_music_bitchord_desktop_DesktopLinuxAudio_nativeSharedLastError(JNIEnv* env, jclass) {
    std::unique_lock<std::mutex> guard(g_shared_mutex);
    return env->NewStringUTF(g_shared.last_error.c_str());
}

}  // extern "C"
