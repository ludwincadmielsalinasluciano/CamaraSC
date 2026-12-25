#pragma once
#include <memory>

#include "ports/Video.h"

struct ID3D11Device;
struct AVBufferRef;
struct AVCodecContext;
struct AVFrame;
struct AVPacket;

namespace camarasc::engine {

/// Descomprime con la tarjeta de video, o con el procesador si ella no puede.
class FfmpegDecoder final : public VideoDecoder {
public:
    explicit FfmpegDecoder(ID3D11Device* device);
    ~FfmpegDecoder() override;

    bool open(const protocol::VideoConfig& config) override;
    bool decode(std::span<const uint8_t> packet, int64_t captureUs, const OnFrame& onFrame) override;
    std::string description() const override;

private:
    struct Release {
        void operator()(AVBufferRef* buffer) const;
        void operator()(AVCodecContext* context) const;
        void operator()(AVFrame* frame) const;
        void operator()(AVPacket* packet) const;
    };
    bool describeFrame(DecodedFrame& out);
    void copyToNv12();

    std::unique_ptr<AVBufferRef, Release> hardware_;
    std::unique_ptr<AVCodecContext, Release> context_;
    std::unique_ptr<AVFrame, Release> frame_;
    std::unique_ptr<AVPacket, Release> packet_;
    std::vector<uint8_t> software_;
};

}  // namespace camarasc::engine
