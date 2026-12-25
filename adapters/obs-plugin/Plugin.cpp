#include <obs-module.h>

#include "PhoneSource.h"

OBS_DECLARE_MODULE()
OBS_MODULE_USE_DEFAULT_LOCALE("camarasc", "es-ES")

MODULE_EXPORT const char* obs_module_name() { return "CamaraSC"; }
MODULE_EXPORT const char* obs_module_description() { return obs_module_text("Description"); }

bool obs_module_load() {
    obs_register_source(&camarasc::obs::PhoneSource::info());
    return true;
}
