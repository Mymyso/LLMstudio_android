cmake_minimum_required(VERSION 3.22.1)
project("llama_jni")

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# To build with full GGUF inference:
# 1. Clone llama.cpp into third_party/llama.cpp
# 2. add_subdirectory(${CMAKE_CURRENT_SOURCE_DIR}/third_party/llama.cpp llama_build)
# 3. Link target_link_libraries(llama_jni PRIVATE llama ggml log android)

add_library(llama_jni SHARED
    llama_jni.cpp
)

find_library(log-lib log)
target_link_libraries(llama_jni PRIVATE ${log-lib})
