cmake_minimum_required(VERSION 3.18)
project(whisper_bubble_bench CXX C)

set(CMAKE_CXX_STANDARD 17)
set(WHISPER_DIR "${CMAKE_SOURCE_DIR}/../shared/whisper.cpp")

set(WHISPER_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP ON CACHE BOOL "" FORCE)

add_subdirectory(${WHISPER_DIR} ${CMAKE_BINARY_DIR}/whisper_build)

add_executable(whisper_bench whisper_bench.cpp)
target_include_directories(whisper_bench PRIVATE ${WHISPER_DIR}/include ${WHISPER_DIR}/ggml/include)
target_link_libraries(whisper_bench PRIVATE whisper)
target_compile_options(whisper_bench PRIVATE -O3)
