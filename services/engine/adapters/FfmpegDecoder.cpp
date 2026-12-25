#include "FfmpegDecoder.h"

#include <d3d11.h>

#include <algorithm>
#include <cstring>

extern "C" {
#include <libavcodec/avcodec.h>
#include <libavutil/hwcontext.h>
#include <libavutil/hwcontext_d3d11va.h>
#include <libavutil/imgutils.h>
}

namespace camarasc::engine {

namespace {
AVPixelFormat preferHardware(AVCodecContext*, const AVPixelFormat* offered) {
    for (const AVPixelFormat* format = offered; *format != AV_PIX_FMT_NONE; ++format) {
        if (*format == AV_PIX_FMT_D3D11) return *format;
    }
    return offered[0];
}

AVBufferRef* wrapDevice(ID3D11Device* device) {
    AVBufferRef* buffer = av_hwdevice_ctx_alloc(AV_HWDEVICE_TYPE_D3D11VA);
    if (!buffer) return nullptr;
    auto* context = reinterpret_cast<AVHWDeviceContext*>(buffer->data);
    auto* d3d = static_cast<AVD3D11VADeviceContext*>(context->hwctx);
    device->AddRef();  // FFmpeg lo libera al destruir su contexto.
    d3d->device = device;
    if (av_hwdevice_ctx_init(buffer) < 0) av_buffer_unref(&buffer);
    return buffer;
}
}  // namespace

void FfmpegDecoder::Release::operator()(AVBufferRef* buffer) const { av_buffer_unref(&buffer); }
void FfmpegDecoder::Release::operator()(AVCodecContext* context) const { avcodec_free_context(&context); }
void FfmpegDecoder::Release::operator()(AVFrame* frame) const { av_frame_free(&frame); }
void FfmpegDecoder::Release::operator()(AVPacket* packet) const { av_packet_free(&packet); }

FfmpegDecoder::FfmpegDecoder(ID3D11Device* device) : hardware_(wrapDevice(device)), frame_(av_frame_alloc()), packet_(av_packet_alloc()) {
    av_log_set_level(AV_LOG_ERROR);
}

FfmpegDecoder::~FfmpegDecoder() = default;

bool FfmpegDecoder::open(const protocol::VideoConfig& config) {
    const AVCodec* codec = avcodec_find_decoder(config.codec == protocol::VideoCodec::Hevc ? AV_CODEC_ID_HEVC : AV_CODEC_ID_H264);
    context_.reset(codec ? avcodec_alloc_context3(codec) : nullptr);
    if (!context_) return false;
    context_->flags |= AV_CODEC_FLAG_LOW_DELAY;
    context_->flags2 |= AV_CODEC_FLAG2_FAST;
    context_->thread_type = FF_THREAD_SLICE;  // Repartir por cuadros añadiría un cuadro de retraso por hilo.
    context_->pkt_timebase = {1, 1'000'000};
    if (hardware_) {
        context_->hw_device_ctx = av_buffer_ref(hardware_.get());
        context_->get_format = preferHardware;
    }
    const auto& parameters = config.parameters;
    context_->extradata = static_cast<uint8_t*>(av_mallocz(parameters.size() + AV_INPUT_BUFFER_PADDING_SIZE));
    if (!context_->extradata) return false;
    std::copy(parameters.begin(), parameters.end(), context_->extradata);
    context_->extradata_size = static_cast<int>(parameters.size());
    return avcodec_open2(context_.get(), codec, nullptr) >= 0;
}

bool FfmpegDecoder::decode(std::span<const uint8_t> packet, int64_t captureUs, const OnFrame& onFrame) {
    if (!context_ || av_new_packet(packet_.get(), static_cast<int>(packet.size())) < 0) return false;
    std::memcpy(packet_->data, packet.data(), packet.size());
    packet_->pts = captureUs;
    const int sent = avcodec_send_packet(context_.get(), packet_.get());
    av_packet_unref(packet_.get());
    if (sent < 0) return false;
    while (avcodec_receive_frame(context_.get(), frame_.get()) >= 0) {
        DecodedFrame decoded;
        if (describeFrame(decoded)) onFrame(decoded);
        av_frame_unref(frame_.get());
    }
    return true;
}

bool FfmpegDecoder::describeFrame(DecodedFrame& out) {
    out.size = {static_cast<uint32_t>(frame_->width), static_cast<uint32_t>(frame_->height)};
    out.captureUs = frame_->pts;
    out.fullRange = frame_->color_range == AVCOL_RANGE_JPEG;
    out.bt601 = frame_->colorspace == AVCOL_SPC_SMPTE170M || frame_->colorspace == AVCOL_SPC_BT470BG;
    if (frame_->format == AV_PIX_FMT_D3D11) {
        out.texture = frame_->data[0];
        out.slice = static_cast<uint32_t>(reinterpret_cast<intptr_t>(frame_->data[1]));
        return true;
    }
    if (frame_->format != AV_PIX_FMT_YUV420P && frame_->format != AV_PIX_FMT_YUVJ420P) return false;
    copyToNv12();
    out.planes = software_;
    return true;
}

void FfmpegDecoder::copyToNv12() {
    const auto width = static_cast<size_t>(frame_->width);
    const auto height = static_cast<size_t>(frame_->height);
    software_.resize(width * height * 3 / 2);
    for (size_t row = 0; row < height; ++row) {
        std::memcpy(software_.data() + row * width, frame_->data[0] + static_cast<ptrdiff_t>(row) * frame_->linesize[0], width);
    }
    uint8_t* chroma = software_.data() + width * height;
    for (size_t row = 0; row < height / 2; ++row) {
        const uint8_t* u = frame_->data[1] + static_cast<ptrdiff_t>(row) * frame_->linesize[1];
        const uint8_t* v = frame_->data[2] + static_cast<ptrdiff_t>(row) * frame_->linesize[2];
        for (size_t column = 0; column < width / 2; ++column) {
            *chroma++ = u[column];
            *chroma++ = v[column];
        }
    }
}

std::string FfmpegDecoder::description() const {
    if (!context_) return {};
    const char* name = context_->codec_id == AV_CODEC_ID_HEVC ? "HEVC" : "H.264";
    return std::string(name) + (context_->pix_fmt == AV_PIX_FMT_D3D11 ? " (tarjeta de video)" : " (procesador)");
}

}  // namespace camarasc::engine
