cmake_minimum_required(VERSION 3.18)

project(whisper_bubble_jni)

set(CMAKE_CXX_STANDARD 17)

if(NOT DEFINED WHISPER_DIR)
    set(WHISPER_DIR "${CMAKE_SOURCE_DIR}/../../../../../shared/whisper.cpp")
endif()

# Read whisper.cpp version
file(READ "${WHISPER_DIR}/CMakeLists.txt" MAIN_CMAKE_CONTENT)
string(REGEX MATCH "project\\(\"whisper\\.cpp\" VERSION ([0-9]+\\.[0-9]+\\.[0-9]+)\\)" VERSION_MATCH "${MAIN_CMAKE_CONTENT}")
if(CMAKE_MATCH_1)
    set(WHISPER_VERSION ${CMAKE_MATCH_1})
else()
    set(WHISPER_VERSION "unknown")
endif()

message(STATUS "WhisperBubble JNI using whisper.cpp version: ${WHISPER_VERSION} at ${WHISPER_DIR}")

# Enable high-speed ARM64 SIMD (FP16 + DotProd + I8MM) + OpenMP for ggml-cpu on Android arm64-v8a
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP ON CACHE BOOL "" FORCE)
if(${ANDROID_ABI} STREQUAL "arm64-v8a")
    set(GGML_CPU_ARM_ARCH "armv8.2-a+fp16+dotprod+i8mm" CACHE STRING "" FORCE)
endif()

set(SOURCE_FILES
    ${WHISPER_DIR}/src/whisper.cpp
    ${CMAKE_SOURCE_DIR}/whisper_jni.c
)

if(EXISTS "${WHISPER_DIR}/src/aneforge/whisper-aneforge.cpp")
    list(APPEND SOURCE_FILES ${WHISPER_DIR}/src/aneforge/whisper-aneforge.cpp)
endif()

find_library(LOG_LIB log)

include(FetchContent)
FetchContent_Declare(ggml SOURCE_DIR ${WHISPER_DIR}/ggml)
FetchContent_MakeAvailable(ggml)

add_library(whisper_bubble SHARED ${SOURCE_FILES})

target_compile_definitions(whisper_bubble PUBLIC GGML_USE_CPU)
target_compile_definitions(whisper_bubble PRIVATE WHISPER_VERSION="${WHISPER_VERSION}")

if(${ANDROID_ABI} STREQUAL "arm64-v8a")
    target_compile_options(whisper_bubble PRIVATE -march=armv8.2-a+fp16+dotprod+i8mm -O3)
else()
    target_compile_options(whisper_bubble PRIVATE -O3)
endif()

target_include_directories(whisper_bubble PRIVATE
    ${WHISPER_DIR}
    ${WHISPER_DIR}/src
    ${WHISPER_DIR}/include
    ${WHISPER_DIR}/ggml/include
    ${WHISPER_DIR}/ggml/src
    ${WHISPER_DIR}/ggml/src/ggml-cpu
)

target_link_libraries(whisper_bubble ${LOG_LIB} android ggml)
