#pragma once
#include <mutex>

#include <wrl/client.h>

#include "CameraSource.h"
#include "ComBase.h"
#include "MfExtras.h"

namespace camarasc {

/// Lo primero que crea Windows: guarda los datos de activación y abre la cámara cuando hace falta.
class CameraActivate final : public ComObject<IMFActivate> {
public:
    static HRESULT create(REFIID iid, void** out);

    STDMETHODIMP QueryInterface(REFIID iid, void** out) override;
    STDMETHODIMP ActivateObject(REFIID iid, void** out) override;
    STDMETHODIMP ShutdownObject() override;
    STDMETHODIMP DetachObject() override;

    // IMFAttributes: todo lo resuelve el almacén de Media Foundation.
    STDMETHODIMP GetItem(REFGUID k, PROPVARIANT* v) override { return items_->GetItem(k, v); }
    STDMETHODIMP GetItemType(REFGUID k, MF_ATTRIBUTE_TYPE* t) override { return items_->GetItemType(k, t); }
    STDMETHODIMP CompareItem(REFGUID k, REFPROPVARIANT v, BOOL* r) override { return items_->CompareItem(k, v, r); }
    STDMETHODIMP Compare(IMFAttributes* o, MF_ATTRIBUTES_MATCH_TYPE t, BOOL* r) override { return items_->Compare(o, t, r); }
    STDMETHODIMP GetUINT32(REFGUID k, UINT32* v) override { return items_->GetUINT32(k, v); }
    STDMETHODIMP GetUINT64(REFGUID k, UINT64* v) override { return items_->GetUINT64(k, v); }
    STDMETHODIMP GetDouble(REFGUID k, double* v) override { return items_->GetDouble(k, v); }
    STDMETHODIMP GetGUID(REFGUID k, GUID* v) override { return items_->GetGUID(k, v); }
    STDMETHODIMP GetStringLength(REFGUID k, UINT32* n) override { return items_->GetStringLength(k, n); }
    STDMETHODIMP GetString(REFGUID k, LPWSTR v, UINT32 c, UINT32* n) override { return items_->GetString(k, v, c, n); }
    STDMETHODIMP GetAllocatedString(REFGUID k, LPWSTR* v, UINT32* n) override { return items_->GetAllocatedString(k, v, n); }
    STDMETHODIMP GetBlobSize(REFGUID k, UINT32* n) override { return items_->GetBlobSize(k, n); }
    STDMETHODIMP GetBlob(REFGUID k, UINT8* v, UINT32 c, UINT32* n) override { return items_->GetBlob(k, v, c, n); }
    STDMETHODIMP GetAllocatedBlob(REFGUID k, UINT8** v, UINT32* n) override { return items_->GetAllocatedBlob(k, v, n); }
    STDMETHODIMP GetUnknown(REFGUID k, REFIID i, void** v) override { return items_->GetUnknown(k, i, v); }
    STDMETHODIMP SetItem(REFGUID k, REFPROPVARIANT v) override { return items_->SetItem(k, v); }
    STDMETHODIMP DeleteItem(REFGUID k) override { return items_->DeleteItem(k); }
    STDMETHODIMP DeleteAllItems() override { return items_->DeleteAllItems(); }
    STDMETHODIMP SetUINT32(REFGUID k, UINT32 v) override { return items_->SetUINT32(k, v); }
    STDMETHODIMP SetUINT64(REFGUID k, UINT64 v) override { return items_->SetUINT64(k, v); }
    STDMETHODIMP SetDouble(REFGUID k, double v) override { return items_->SetDouble(k, v); }
    STDMETHODIMP SetGUID(REFGUID k, REFGUID v) override { return items_->SetGUID(k, v); }
    STDMETHODIMP SetString(REFGUID k, LPCWSTR v) override { return items_->SetString(k, v); }
    STDMETHODIMP SetBlob(REFGUID k, const UINT8* v, UINT32 n) override { return items_->SetBlob(k, v, n); }
    STDMETHODIMP SetUnknown(REFGUID k, IUnknown* v) override { return items_->SetUnknown(k, v); }
    STDMETHODIMP LockStore() override { return items_->LockStore(); }
    STDMETHODIMP UnlockStore() override { return items_->UnlockStore(); }
    STDMETHODIMP GetCount(UINT32* n) override { return items_->GetCount(n); }
    STDMETHODIMP GetItemByIndex(UINT32 i, GUID* k, PROPVARIANT* v) override { return items_->GetItemByIndex(i, k, v); }
    STDMETHODIMP CopyAllItems(IMFAttributes* target) override { return items_->CopyAllItems(target); }

private:
    CameraActivate() = default;

    std::mutex lock_;
    Microsoft::WRL::ComPtr<IMFAttributes> items_;
    Microsoft::WRL::ComPtr<CameraSource> source_;
};

}  // namespace camarasc
