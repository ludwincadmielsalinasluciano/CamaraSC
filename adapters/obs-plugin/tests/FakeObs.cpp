// Un OBS de mentira con solo lo que usa el plugin. Permite probarlo sin instalar OBS.
// Sin marcas de exportación el enlazador exporta todas las funciones, que es lo que se necesita aquí.

#include <obs-module.h>
#include <util/platform.h>

#include <chrono>

#include "FakeObs.h"

namespace {
FakeObsState state;
}

extern "C" {
FakeObsState* fake_obs_state() { return &state; }

lookup_t* obs_module_load_locale(obs_module_t*, const char*, const char*) { return nullptr; }
bool text_lookup_getstr(lookup_t*, const char*, const char**) { return false; }
void text_lookup_destroy(lookup_t*) {}
void obs_register_source_s(const obs_source_info* info, size_t size) {
    state.source = info;
    state.sizeMatches = size == sizeof(obs_source_info);
}
uint64_t os_gettime_ns() { return static_cast<uint64_t>(std::chrono::steady_clock::now().time_since_epoch().count()); }
void obs_source_set_async_unbuffered(obs_source_t*, bool unbuffered) { state.unbuffered = unbuffered; }
bool video_format_get_parameters_for_format(video_colorspace, video_range_type, video_format, float*, float*, float*) { return true; }
void obs_source_output_video(obs_source_t*, const obs_source_frame* frame) {
    state.width = frame->width;
    state.height = frame->height;
    state.firstLuma = frame->data[0][0];
    state.firstChroma = frame->data[1][0];
    state.videoTimeNs = frame->timestamp;
    ++state.videoFrames;
}
void obs_source_output_audio(obs_source_t*, const obs_source_audio* audio) {
    state.sampleRate = audio->samples_per_sec;
    state.audioTimeNs = audio->timestamp;
    state.audioSamples += audio->frames;
}
}
