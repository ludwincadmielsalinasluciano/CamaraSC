// Agrega o quita "CamaraSC" de la lista de cámaras de Windows. Antes hay que registrar la DLL.

#include <windows.h>

#include <cstdio>
#include <string>

#include <wrl/client.h>

#include "CameraId.h"
#include "MfExtras.h"

namespace {
constexpr int kSoftwareCamera = 0;
constexpr int kUntilRemoved = 1;
constexpr int kThisUser = 0;

HRESULT openCamera(IMFVirtualCamera** camera) {
    const auto create = camarasc::mf::sensorGroupFunction<camarasc::mf::CreateVirtualCamera>("MFCreateVirtualCamera");
    if (!create) return E_NOTIMPL;
    return create(kSoftwareCamera, kUntilRemoved, kThisUser, kCameraName, kCameraClsidText, nullptr, 0, camera);
}

HRESULT run(const std::wstring& action) {
    Microsoft::WRL::ComPtr<IMFVirtualCamera> camera;
    RETURN_IF_FAILED(openCamera(&camera));
    return action == L"quitar" ? camera->Remove() : camera->Start(nullptr);
}

const char* explain(HRESULT result) {
    if (result == E_NOTIMPL) return "Esta versión de Windows no admite cámaras virtuales. Hace falta Windows 11.";
    if (result == E_ACCESSDENIED)
        return "Windows no dio permiso. Revisa Configuración > Privacidad > Cámara, y que la DLL esté en Archivos de programa.";
    if (result == REGDB_E_CLASSNOTREG) return "Falta registrar la DLL de la cámara.";
    return "Windows no pudo completar la operación.";
}
}  // namespace

int wmain(int argc, wchar_t** argv) {
    SetConsoleOutputCP(CP_UTF8);
    const std::wstring action = argc == 2 ? argv[1] : L"";
    if (action != L"agregar" && action != L"quitar") {
        std::puts("Uso: camera-setup agregar | quitar");
        return 2;
    }
    CoInitializeEx(nullptr, COINIT_MULTITHREADED);
    HRESULT result = MFStartup(MF_VERSION);
    if (SUCCEEDED(result)) result = run(action);
    MFShutdown();
    if (FAILED(result)) {
        std::printf("%s (0x%08lx)\n", explain(result), static_cast<unsigned long>(result));
        return 1;
    }
    std::puts(action == L"quitar" ? "Cámara CamaraSC quitada." : "Cámara CamaraSC lista.");
    return 0;
}
