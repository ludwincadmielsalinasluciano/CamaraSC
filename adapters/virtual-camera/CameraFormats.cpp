#include "CameraFormats.h"

#include "framebus/FrameBus.h"

using Microsoft::WRL::ComPtr;

namespace camarasc::formats {

namespace {
struct Format {
    UINT32 width;
    UINT32 height;
    UINT32 fps;
};
constexpr Format kFormats[] = {{1920, 1080, 30}, {1280, 720, 30}, {1920, 1080, 60}, {1280, 720, 60}};
constexpr UINT32 kBitsPerByte = 8;

constexpr GUID kProfileHighFrameRate = {0x566e6113, 0x8c35, 0x48e7, {0xb8, 0x9f, 0xd2, 0x3f, 0xdc, 0x12, 0x19, 0xdc}};

HRESULT createType(const Format& format, IMFMediaType** type) {
    const UINT32 frameBytes = bus::nv12Bytes(format.width, format.height);
    ComPtr<IMFMediaType> created;
    RETURN_IF_FAILED(MFCreateMediaType(&created));
    RETURN_IF_FAILED(created->SetGUID(MF_MT_MAJOR_TYPE, MFMediaType_Video));
    RETURN_IF_FAILED(created->SetGUID(MF_MT_SUBTYPE, MFVideoFormat_NV12));
    RETURN_IF_FAILED(created->SetUINT32(MF_MT_INTERLACE_MODE, MFVideoInterlace_Progressive));
    RETURN_IF_FAILED(created->SetUINT32(MF_MT_ALL_SAMPLES_INDEPENDENT, TRUE));
    RETURN_IF_FAILED(created->SetUINT32(MF_MT_FIXED_SIZE_SAMPLES, TRUE));
    RETURN_IF_FAILED(created->SetUINT32(MF_MT_SAMPLE_SIZE, frameBytes));
    RETURN_IF_FAILED(created->SetUINT32(MF_MT_DEFAULT_STRIDE, format.width));
    RETURN_IF_FAILED(created->SetUINT32(MF_MT_AVG_BITRATE, frameBytes * format.fps * kBitsPerByte));
    RETURN_IF_FAILED(created->SetUINT32(MF_MT_YUV_MATRIX, MFVideoTransferMatrix_BT709));
    RETURN_IF_FAILED(created->SetUINT32(MF_MT_VIDEO_NOMINAL_RANGE, MFNominalRange_16_235));
    RETURN_IF_FAILED(MFSetAttributeSize(created.Get(), MF_MT_FRAME_SIZE, format.width, format.height));
    RETURN_IF_FAILED(MFSetAttributeRatio(created.Get(), MF_MT_FRAME_RATE, format.fps, 1));
    RETURN_IF_FAILED(MFSetAttributeRatio(created.Get(), MF_MT_PIXEL_ASPECT_RATIO, 1, 1));
    *type = created.Detach();
    return S_OK;
}

HRESULT addProfile(IMFSensorProfileCollection* collection, REFGUID kind, LPCWSTR filter) {
    static const auto createProfile = mf::sensorGroupFunction<mf::CreateSensorProfile>("MFCreateSensorProfile");
    if (!createProfile) return E_NOTIMPL;
    ComPtr<IMFSensorProfile> profile;
    RETURN_IF_FAILED(createProfile(kind, 0, nullptr, &profile));
    RETURN_IF_FAILED(profile->AddProfileFilter(kStreamId, filter));
    return collection->AddProfile(profile.Get());
}
}  // namespace

HRESULT createTypes(std::vector<ComPtr<IMFMediaType>>& types) {
    for (const auto& format : kFormats) {
        ComPtr<IMFMediaType> type;
        RETURN_IF_FAILED(createType(format, &type));
        types.push_back(std::move(type));
    }
    return S_OK;
}

HRESULT describeStream(IMFAttributes* attributes) {
    RETURN_IF_FAILED(attributes->SetGUID(MF_DEVICESTREAM_STREAM_CATEGORY, kPinVideoCapture));
    RETURN_IF_FAILED(attributes->SetUINT32(MF_DEVICESTREAM_STREAM_ID, kStreamId));
    RETURN_IF_FAILED(attributes->SetUINT32(MF_DEVICESTREAM_FRAMESERVER_SHARED, TRUE));
    return attributes->SetUINT32(MF_DEVICESTREAM_ATTRIBUTE_FRAMESOURCE_TYPES, kFrameSourceColor);
}

HRESULT addProfiles(IMFAttributes* sourceAttributes) {
    const auto createCollection = mf::sensorGroupFunction<mf::CreateSensorProfileCollection>("MFCreateSensorProfileCollection");
    if (!createCollection) return E_NOTIMPL;
    ComPtr<IMFSensorProfileCollection> collection;
    RETURN_IF_FAILED(createCollection(&collection));
    RETURN_IF_FAILED(addProfile(collection.Get(), kProfileLegacy, L"((RES==;FRT<=30,1;SUT==))"));
    RETURN_IF_FAILED(addProfile(collection.Get(), kProfileHighFrameRate, L"((RES==;FRT>=60,1;SUT==))"));
    return sourceAttributes->SetUnknown(MF_DEVICEMFT_SENSORPROFILE_COLLECTION, collection.Get());
}

}  // namespace camarasc::formats
