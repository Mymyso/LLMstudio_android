cmake_minimum_required(VERSION 3.22.1)
project("llama_jni")

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

# ---------------------------------------------------------------------------
# Real GGUF inference backend: pulls upstream llama.cpp source at CMake
# *configure* time (on your machine, inside Android Studio / the NDK build),
# builds it as a static dependency, and links it into libllama_jni.so.
#
# This requires network access the first time you Gradle-sync/build after
# pulling this change (CMake clones the tagged commit via git). Subsequent
# builds reuse the already-fetched source under the Gradle module's CMake
# build directory, so you are not re-downloading on every build.
#
# Pin to a specific tag so builds are reproducible. llama.cpp moved to
# semantic versioning with v1.0.0 (2026-11-13); bump this yourself to pick
# up newer model-architecture support.
# ---------------------------------------------------------------------------
include(FetchContent)

set(LLAMA_CPP_GIT_TAG "v1.0.0" CACHE STRING "llama.cpp tag/commit to build against")

# Keep the upstream build minimal: we only need the core libllama + ggml
# libraries, not its CLI tools, server, examples, or test suite.
set(LLAMA_BUILD_COMMON OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
set(LLAMA_CURL OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)      # OpenMP is not reliably available via the NDK toolchain.
set(GGML_LLAMAFILE OFF CACHE BOOL "" FORCE)   # llamafile backend does not target Android.
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE) # statically link llama/ggml into our one .so.

FetchContent_Declare(
    llama_cpp
    GIT_REPOSITORY https://github.com/ggml-org/llama.cpp.git
    GIT_TAG ${LLAMA_CPP_GIT_TAG}
    GIT_SHALLOW TRUE
)
FetchContent_MakeAvailable(llama_cpp)

add_library(llama_jni SHARED
    llama_jni.cpp
)

find_library(log-lib log)
find_library(android-lib android)

target_link_libraries(llama_jni
    PRIVATE
        llama
        ggml
        ${log-lib}
        ${android-lib}
)
