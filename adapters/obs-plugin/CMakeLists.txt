set(OBS_HEADERS ${CSC_DEPS}/obs-studio/libobs ${CMAKE_CURRENT_SOURCE_DIR}/config)
set(OBS_IMPORT ${CMAKE_CURRENT_BINARY_DIR}/obs-import.a)
get_filename_component(TOOLCHAIN_BIN ${CMAKE_CXX_COMPILER} DIRECTORY)

add_custom_command(OUTPUT ${OBS_IMPORT}
    COMMAND ${TOOLCHAIN_BIN}/llvm-dlltool -m i386:x86-64 -d ${CMAKE_CURRENT_SOURCE_DIR}/obs.def -l ${OBS_IMPORT}
    DEPENDS obs.def)

add_library(csc_obs_plugin SHARED Plugin.cpp PhoneSource.cpp LipSync.cpp ${OBS_IMPORT})
set_target_properties(csc_obs_plugin PROPERTIES PREFIX "" OUTPUT_NAME "camarasc")
target_include_directories(csc_obs_plugin SYSTEM PRIVATE ${OBS_HEADERS})
target_link_libraries(csc_obs_plugin PRIVATE csc_framebus ${OBS_IMPORT})

# El OBS de mentira vive en su propia carpeta, para que nunca acabe junto al programa.
set(TEST_DIR ${CMAKE_BINARY_DIR}/obs-test)
add_library(fake_obs SHARED tests/FakeObs.cpp)
set_target_properties(fake_obs PROPERTIES PREFIX "" OUTPUT_NAME "obs" RUNTIME_OUTPUT_DIRECTORY ${TEST_DIR})
target_include_directories(fake_obs SYSTEM PRIVATE ${OBS_HEADERS})

add_executable(obs-plugin-test tests/PluginTest.cpp tests/LipSyncTest.cpp LipSync.cpp)
set_target_properties(obs-plugin-test PROPERTIES RUNTIME_OUTPUT_DIRECTORY ${TEST_DIR})
target_include_directories(obs-plugin-test SYSTEM PRIVATE ${OBS_HEADERS})
target_include_directories(obs-plugin-test PRIVATE ${CMAKE_CURRENT_SOURCE_DIR})
target_link_libraries(obs-plugin-test PRIVATE csc_framebus)
add_dependencies(obs-plugin-test fake_obs csc_obs_plugin)
add_custom_command(TARGET obs-plugin-test POST_BUILD
    COMMAND ${CMAKE_COMMAND} -E copy_if_different $<TARGET_FILE:csc_obs_plugin> ${TEST_DIR})
add_test(NAME obs-plugin COMMAND obs-plugin-test WORKING_DIRECTORY ${TEST_DIR})
