#pragma once
#include <unknwn.h>

#include <atomic>

namespace camarasc {

/// Objetos COM vivos en la DLL: mientras haya alguno, Windows no puede descargarla.
inline std::atomic<long>& liveObjects() {
    static std::atomic<long> count{0};
    return count;
}

/// Cuenta de referencias común. Cada clase escribe su propio QueryInterface.
template <typename... Interfaces>
class ComObject : public Interfaces... {
public:
    ComObject() { ++liveObjects(); }
    ComObject(const ComObject&) = delete;
    ComObject& operator=(const ComObject&) = delete;

    ULONG STDMETHODCALLTYPE AddRef() override { return ++references_; }
    ULONG STDMETHODCALLTYPE Release() override {
        const ULONG left = --references_;
        if (left == 0) delete this;
        return left;
    }

protected:
    virtual ~ComObject() { --liveObjects(); }

    /// Entrega `self` con una referencia más. Para usar dentro de QueryInterface.
    template <typename Interface>
    static HRESULT give(Interface* self, void** out) {
        self->AddRef();
        *out = self;
        return S_OK;
    }

private:
    std::atomic<ULONG> references_{1};
};

}  // namespace camarasc
