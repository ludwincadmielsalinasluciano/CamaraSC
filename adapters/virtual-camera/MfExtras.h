#pragma once
// Piezas de Media Foundation que LLVM-MinGW no declara. Identificadores y orden de funciones
// tomados de los metadatos oficiales de Windows (microsoft/windows-rs).

#include <windows.h>
#include <mfapi.h>
#include <mferror.h>
#include <mfidl.h>
#include <ks.h>
#include <ksproxy.h>

inline constexpr GUID MF_DEVICESTREAM_STREAM_ID = {0x11bd5120, 0xd124, 0x446b, {0x88, 0xe6, 0x17, 0x06, 0x02, 0x57, 0xff, 0xf9}};
inline constexpr GUID MF_DEVICESTREAM_STREAM_CATEGORY = {0x2939e7b8, 0xa62e, 0x4579, {0xb6, 0x74, 0xd4, 0x07, 0x3d, 0xfa, 0xbb, 0xba}};
inline constexpr GUID MF_DEVICESTREAM_FRAMESERVER_SHARED = {0x1cb378e9, 0xb279, 0x41d4, {0xaf, 0x97, 0x34, 0xa2, 0x43, 0xe6, 0x83, 0x20}};
inline constexpr GUID MF_DEVICESTREAM_ATTRIBUTE_FRAMESOURCE_TYPES = {
    0x17145fd1, 0x1b2b, 0x423c, {0x80, 0x01, 0x2b, 0x68, 0x33, 0xed, 0x35, 0x88}};
inline constexpr GUID MF_DEVICEMFT_SENSORPROFILE_COLLECTION = {
    0x36ebdc44, 0xb12c, 0x441b, {0x89, 0xf4, 0x08, 0xb2, 0xf4, 0x1a, 0x9c, 0xfc}};
inline constexpr GUID MF_VIRTUALCAMERA_PROVIDE_ASSOCIATED_CAMERA_SOURCES = {
    0xf0273718, 0x4a4d, 0x4ac5, {0xa1, 0x5d, 0x30, 0x5e, 0xb5, 0xe9, 0x06, 0x67}};
inline constexpr GUID kPinVideoCapture = {0xfb6c4281, 0x0353, 0x11d1, {0x90, 0x5f, 0x00, 0x00, 0xc0, 0xcc, 0x16, 0xba}};
inline constexpr GUID kProfileLegacy = {0xb4894d81, 0x62b7, 0x4eec, {0x87, 0x40, 0x80, 0x65, 0x8c, 0x4a, 0x9d, 0x3e}};
inline constexpr UINT32 kFrameSourceColor = 1;

__CRT_UUID_DECL(IKsControl, 0x28f54685, 0x06fd, 0x11d2, 0xb2, 0x7a, 0x00, 0xa0, 0xc9, 0x22, 0x31, 0x96)

MIDL_INTERFACE("c5bc37d6-75c7-46a1-a132-81b5f723c20f")
IMFMediaStream2 : public IMFMediaStream {
    virtual HRESULT STDMETHODCALLTYPE SetStreamState(MF_STREAM_STATE state) = 0;
    virtual HRESULT STDMETHODCALLTYPE GetStreamState(MF_STREAM_STATE * state) = 0;
};
__CRT_UUID_DECL(IMFMediaStream2, 0xc5bc37d6, 0x75c7, 0x46a1, 0xa1, 0x32, 0x81, 0xb5, 0xf7, 0x23, 0xc2, 0x0f)

struct SENSORPROFILEID {
    GUID Type;
    UINT32 Index;
    UINT32 Unused;
};

MIDL_INTERFACE("22f765d1-8dab-4107-846d-56baf72215e7")
IMFSensorProfile : public IUnknown {
    virtual HRESULT STDMETHODCALLTYPE GetProfileId(SENSORPROFILEID * id) = 0;
    virtual HRESULT STDMETHODCALLTYPE AddProfileFilter(UINT32 streamId, LPCWSTR filter) = 0;
    virtual HRESULT STDMETHODCALLTYPE IsMediaTypeSupported(UINT32 streamId, IMFMediaType * type, BOOL * supported) = 0;
    virtual HRESULT STDMETHODCALLTYPE AddBlockedControl(LPCWSTR control) = 0;
};

MIDL_INTERFACE("c95ea55b-0187-48be-9353-8d2507662351")
IMFSensorProfileCollection : public IUnknown {
    virtual DWORD STDMETHODCALLTYPE GetProfileCount() = 0;
    virtual HRESULT STDMETHODCALLTYPE GetProfile(DWORD index, IMFSensorProfile * *profile) = 0;
    virtual HRESULT STDMETHODCALLTYPE AddProfile(IMFSensorProfile * profile) = 0;
    virtual HRESULT STDMETHODCALLTYPE FindProfile(SENSORPROFILEID * id, IMFSensorProfile * *profile) = 0;
    virtual void STDMETHODCALLTYPE RemoveProfileByIndex(DWORD index) = 0;
    virtual void STDMETHODCALLTYPE RemoveProfile(SENSORPROFILEID * id) = 0;
};

MIDL_INTERFACE("1c08a864-ef6c-4c75-af59-5f2d68da9563")
IMFVirtualCamera : public IMFAttributes {
    virtual HRESULT STDMETHODCALLTYPE AddDeviceSourceInfo(LPCWSTR info) = 0;
    virtual HRESULT STDMETHODCALLTYPE AddProperty(const void* key, ULONG type, const BYTE* data, ULONG bytes) = 0;
    virtual HRESULT STDMETHODCALLTYPE AddRegistryEntry(LPCWSTR entry, LPCWSTR subkey, DWORD type, const BYTE* data, ULONG bytes) = 0;
    virtual HRESULT STDMETHODCALLTYPE Start(IMFAsyncCallback * callback) = 0;
    virtual HRESULT STDMETHODCALLTYPE Stop() = 0;
    virtual HRESULT STDMETHODCALLTYPE Remove() = 0;
    // clang-format off
    virtual HRESULT STDMETHODCALLTYPE GetMediaSource(IMFMediaSource** source) = 0;
    // clang-format on
    // Siguen SendCameraProperty, CreateSyncEvent, CreateSyncSemaphore y Shutdown: aquí no se usan.
};

namespace camarasc::mf {

/// Busca en mfsensorgroup.dll una función que la librería de importación de LLVM-MinGW no incluye.
template <typename Function>
Function sensorGroupFunction(const char* name) {
    static const HMODULE library = LoadLibraryExW(L"mfsensorgroup.dll", nullptr, LOAD_LIBRARY_SEARCH_SYSTEM32);
    return library ? reinterpret_cast<Function>(GetProcAddress(library, name)) : nullptr;
}

using CreateVirtualCamera = HRESULT(WINAPI*)(int type, int lifetime, int access, LPCWSTR name, LPCWSTR sourceId, const GUID* categories,
                                             ULONG categoryCount, IMFVirtualCamera** camera);
using CreateSensorProfile = HRESULT(WINAPI*)(REFGUID type, UINT32 index, LPCWSTR constraints, IMFSensorProfile** profile);
using CreateSensorProfileCollection = HRESULT(WINAPI*)(IMFSensorProfileCollection** collection);

}  // namespace camarasc::mf

#define RETURN_IF_FAILED(expression)          \
    do {                                      \
        const HRESULT result_ = (expression); \
        if (FAILED(result_)) return result_;  \
    } while (false)
