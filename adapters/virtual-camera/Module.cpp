// Puerta de entrada de la DLL: Windows la registra y le pide la cámara por aquí.

#include <windows.h>

#include <iterator>
#include <new>
#include <string>

#include "CameraActivate.h"
#include "CameraId.h"

namespace camarasc {
namespace {

HINSTANCE g_module = nullptr;

class CameraFactory final : public ComObject<IClassFactory> {
public:
    STDMETHODIMP QueryInterface(REFIID iid, void** out) override {
        if (!out) return E_POINTER;
        if (iid == __uuidof(IUnknown) || iid == __uuidof(IClassFactory)) return give(static_cast<IClassFactory*>(this), out);
        *out = nullptr;
        return E_NOINTERFACE;
    }
    STDMETHODIMP CreateInstance(IUnknown* outer, REFIID iid, void** out) override {
        if (!out) return E_POINTER;
        *out = nullptr;
        return outer ? CLASS_E_NOAGGREGATION : CameraActivate::create(iid, out);
    }
    STDMETHODIMP LockServer(BOOL lock) override {
        liveObjects() += lock ? 1 : -1;
        return S_OK;
    }
};

std::wstring classKey() { return std::wstring(L"Software\\Classes\\CLSID\\") + kCameraClsidText; }

HRESULT writeValue(const std::wstring& key, const wchar_t* name, const std::wstring& value) {
    const auto bytes = static_cast<DWORD>((value.size() + 1) * sizeof(wchar_t));
    // HKLM: el servicio de cámara de Windows usa otra cuenta y no ve el registro del usuario.
    return HRESULT_FROM_WIN32(RegSetKeyValueW(HKEY_LOCAL_MACHINE, key.c_str(), name, REG_SZ, value.c_str(), bytes));
}

}  // namespace
}  // namespace camarasc

BOOL WINAPI DllMain(HINSTANCE module, DWORD reason, LPVOID) {
    if (reason == DLL_PROCESS_ATTACH) {
        camarasc::g_module = module;
        DisableThreadLibraryCalls(module);
    }
    return TRUE;
}

STDAPI DllGetClassObject(REFCLSID clsid, REFIID iid, void** out) {
    if (!out) return E_POINTER;
    *out = nullptr;
    if (clsid != kCameraClsid) return CLASS_E_CLASSNOTAVAILABLE;
    Microsoft::WRL::ComPtr<camarasc::CameraFactory> factory;
    factory.Attach(new (std::nothrow) camarasc::CameraFactory());
    return factory ? factory->QueryInterface(iid, out) : E_OUTOFMEMORY;
}

STDAPI DllCanUnloadNow() { return camarasc::liveObjects() == 0 ? S_OK : S_FALSE; }

STDAPI DllRegisterServer() {
    wchar_t path[MAX_PATH] = {};
    const DWORD length = GetModuleFileNameW(camarasc::g_module, path, static_cast<DWORD>(std::size(path)));
    if (length == 0 || length == std::size(path)) return HRESULT_FROM_WIN32(ERROR_BAD_PATHNAME);
    const std::wstring key = camarasc::classKey();
    RETURN_IF_FAILED(camarasc::writeValue(key, nullptr, kCameraName));
    RETURN_IF_FAILED(camarasc::writeValue(key + L"\\InProcServer32", nullptr, path));
    return camarasc::writeValue(key + L"\\InProcServer32", L"ThreadingModel", L"Both");
}

STDAPI DllUnregisterServer() {
    const LSTATUS status = RegDeleteTreeW(HKEY_LOCAL_MACHINE, camarasc::classKey().c_str());
    return status == ERROR_FILE_NOT_FOUND ? S_OK : HRESULT_FROM_WIN32(status);
}
