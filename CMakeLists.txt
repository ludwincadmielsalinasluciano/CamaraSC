cmake_minimum_required(VERSION 3.24)
project(CamaraSC LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_EXPORT_COMPILE_COMMANDS ON)  # Para clang-tidy.
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)
set(CMAKE_EXPORT_COMPILE_COMMANDS ON)
set(CMAKE_RUNTIME_OUTPUT_DIRECTORY ${CMAKE_BINARY_DIR}/bin)
set(CMAKE_LIBRARY_OUTPUT_DIRECTORY ${CMAKE_BINARY_DIR}/bin)
set(CSC_DEPS ${CMAKE_SOURCE_DIR}/third_party/_deps)

# Todo va dentro de cada programa: no hay que repartir las DLL del compilador.
add_link_options(-static)
add_compile_definitions(UNICODE _UNICODE WIN32_LEAN_AND_MEAN NOMINMAX _WIN32_WINNT=0x0A00 NTDDI_VERSION=0x0A00000C)
add_compile_options(-Wall -Wextra -Wshadow -Wconversion -Wno-sign-conversion -Wno-microsoft-exception-spec)

enable_testing()

add_subdirectory(libs/native)
add_subdirectory(adapters/virtual-camera)
add_subdirectory(services/engine)
add_subdirectory(adapters/obs-plugin)
