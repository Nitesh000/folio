cmake_minimum_required(VERSION 3.22)
project(folio_llama C CXX)

include(FetchContent)

# Pinned llama.cpp release. Bump deliberately; the C API changes between releases.
set(LLAMA_CPP_TAG b8999)

set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_COMMON OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
set(LLAMA_CURL OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE ON CACHE BOOL "" FORCE)

if (ANDROID_ABI STREQUAL "arm64-v8a")
    # dotprod + fp16 arithmetic: every 64-bit phone CPU from ~2018 (Cortex-A55/A75 and later).
    # Folio checks /proc/cpuinfo for "asimddp" before loading this library.
    set(GGML_CPU_ARM_ARCH "armv8.2-a+dotprod+fp16" CACHE STRING "" FORCE)
endif()

FetchContent_Declare(
    llama_cpp
    GIT_REPOSITORY https://github.com/ggml-org/llama.cpp.git
    GIT_TAG ${LLAMA_CPP_TAG}
    GIT_SHALLOW TRUE
)
FetchContent_MakeAvailable(llama_cpp)

add_library(folio_llama SHARED folio_llama.cpp)
target_link_libraries(folio_llama PRIVATE llama ggml android log)
target_compile_options(folio_llama PRIVATE -O3 -fvisibility=hidden)
# 16 KB page size support (required by Google Play for Android 15+ devices).
target_link_options(folio_llama PRIVATE "-Wl,-z,max-page-size=16384")
