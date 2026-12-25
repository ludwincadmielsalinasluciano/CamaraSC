add_library(csc_framebus STATIC framebus/FrameBus.cpp)
target_include_directories(csc_framebus PUBLIC ${CMAKE_CURRENT_SOURCE_DIR})

add_executable(framebus-test framebus/FrameBusTest.cpp)
target_link_libraries(framebus-test PRIVATE csc_framebus)
add_test(NAME framebus COMMAND framebus-test)
