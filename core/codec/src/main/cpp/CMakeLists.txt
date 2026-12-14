cmake_minimum_required(VERSION 3.22)
project(nrl_codec LANGUAGES C CXX)

set(CMAKE_C_STANDARD 99)
set(CMAKE_C_STANDARD_REQUIRED ON)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

file(GLOB_RECURSE NRL_OPUS_SOURCES CONFIGURE_DEPENDS "${CMAKE_CURRENT_SOURCE_DIR}/opus/src/*.c")
add_library(nrl_opus STATIC ${NRL_OPUS_SOURCES})
target_include_directories(nrl_opus
    PUBLIC "${CMAKE_CURRENT_SOURCE_DIR}/opus/include"
    PRIVATE
        "${CMAKE_CURRENT_SOURCE_DIR}/opus/src"
        "${CMAKE_CURRENT_SOURCE_DIR}/opus/src/celt"
        "${CMAKE_CURRENT_SOURCE_DIR}/opus/src/silk"
        "${CMAKE_CURRENT_SOURCE_DIR}/opus/src/silk/fixed"
        "${CMAKE_CURRENT_SOURCE_DIR}/opus/src/silk/float"
)
target_compile_definitions(nrl_opus PRIVATE OPUS_BUILD HAVE_CONFIG_H FIXED_POINT=1)
target_compile_options(nrl_opus PRIVATE -w -fvisibility=hidden)
set_target_properties(nrl_opus PROPERTIES POSITION_INDEPENDENT_CODE ON)

file(GLOB NRL_DMR_SOURCES CONFIGURE_DEPENDS "${CMAKE_CURRENT_SOURCE_DIR}/dmr/mbe/*.cc")
add_library(nrl_dmr STATIC "${CMAKE_CURRENT_SOURCE_DIR}/dmr/CDMR.cpp" ${NRL_DMR_SOURCES})
target_include_directories(nrl_dmr
    PUBLIC "${CMAKE_CURRENT_SOURCE_DIR}/dmr/include"
    PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}/dmr/mbe"
)
set_target_properties(nrl_dmr PROPERTIES POSITION_INDEPENDENT_CODE ON)

if(ANDROID)
    add_library(nrl_codec SHARED "${CMAKE_CURRENT_SOURCE_DIR}/jni/nrl_codec_jni.cpp")
    target_link_libraries(nrl_codec PRIVATE nrl_opus nrl_dmr log)
else()
    enable_testing()
    add_executable(nrl_opus_test "${CMAKE_CURRENT_SOURCE_DIR}/../../test/cpp/opus_test.cpp")
    target_link_libraries(nrl_opus_test PRIVATE nrl_opus)
    add_test(NAME opus COMMAND nrl_opus_test)

    add_executable(nrl_ambe_test "${CMAKE_CURRENT_SOURCE_DIR}/../../test/cpp/ambe_test.cpp")
    target_link_libraries(nrl_ambe_test PRIVATE nrl_dmr)
    add_test(NAME ambe COMMAND nrl_ambe_test)

    add_executable(nrl_multiply_high_test "${CMAKE_CURRENT_SOURCE_DIR}/../../test/cpp/multiply_high_test.cpp")
    target_include_directories(nrl_multiply_high_test PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}/dmr/mbe")
    add_test(NAME multiply_high COMMAND nrl_multiply_high_test)
endif()
