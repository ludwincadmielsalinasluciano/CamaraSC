set(CSC_MF_LIBS mfplat mf mfuuid ole32 uuid advapi32)

add_library(csc_virtual_camera SHARED
    Module.cpp CameraActivate.cpp CameraSource.cpp CameraStream.cpp CameraFormats.cpp FrameSupplier.cpp exports.def)
set_target_properties(csc_virtual_camera PROPERTIES PREFIX "" OUTPUT_NAME "CamaraSC.VirtualCamera")
target_link_libraries(csc_virtual_camera PRIVATE csc_framebus ${CSC_MF_LIBS})

add_executable(camera-setup CameraSetup.cpp)
target_compile_options(camera-setup PRIVATE -municode)
target_link_options(camera-setup PRIVATE -municode)
target_link_libraries(camera-setup PRIVATE ${CSC_MF_LIBS})

add_executable(virtual-camera-test VirtualCameraTest.cpp)
target_link_libraries(virtual-camera-test PRIVATE csc_framebus mfreadwrite ${CSC_MF_LIBS})
add_dependencies(virtual-camera-test csc_virtual_camera)
add_test(NAME virtual-camera COMMAND virtual-camera-test)
