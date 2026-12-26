set(FFMPEG ${CSC_DEPS}/ffmpeg)

add_library(csc_engine STATIC
    app/Engine.cpp
    domain/ViewTransform.cpp
    adapters/BusOutputs.cpp adapters/ControlClient.cpp adapters/D3dCompositor.cpp adapters/D3dDevice.cpp
    adapters/FfmpegDecoder.cpp adapters/MediaPipeServer.cpp adapters/RenderTarget.cpp adapters/StandbyImage.cpp
    adapters/StateJson.cpp)
target_include_directories(csc_engine PUBLIC ${CMAKE_CURRENT_SOURCE_DIR})
target_include_directories(csc_engine SYSTEM PUBLIC ${FFMPEG}/include ${CSC_DEPS}/json)
target_link_libraries(csc_engine PUBLIC csc_framebus
    ${FFMPEG}/lib/libavcodec.dll.a ${FFMPEG}/lib/libavutil.dll.a d3d11 dxgi d3dcompiler dxguid gdi32 winhttp ole32 uuid)

add_executable(engine app/main.cpp)
target_link_libraries(engine PRIVATE csc_engine)

file(GLOB FFMPEG_DLLS ${FFMPEG}/bin/avcodec-*.dll ${FFMPEG}/bin/avutil-*.dll ${FFMPEG}/bin/swresample-*.dll)
add_custom_command(TARGET engine POST_BUILD
    COMMAND ${CMAKE_COMMAND} -E copy_if_different ${FFMPEG_DLLS} $<TARGET_FILE_DIR:engine>)

add_executable(engine-test tests/ViewTransformTest.cpp tests/StateJsonTest.cpp tests/MediaPipeTest.cpp
    tests/PipelineTest.cpp tests/main.cpp)
target_link_libraries(engine-test PRIVATE csc_engine)
target_compile_definitions(engine-test PRIVATE CSC_TEST_DATA="${CMAKE_CURRENT_SOURCE_DIR}/tests/data"
    CSC_CONTRACT_EXAMPLES="${CMAKE_SOURCE_DIR}/contracts/examples/control")
add_dependencies(engine-test engine)
add_test(NAME engine COMMAND engine-test)
