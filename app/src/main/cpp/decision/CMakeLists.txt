cmake_minimum_required(VERSION 3.22)
project(docklet_decision LANGUAGES C CXX)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
# 断言中的 __FILE__ 也会进入已剥离符号的发布库，包含 llama.cpp 子目录。
get_filename_component(DOCKLET_ANDROID_ROOT "${CMAKE_CURRENT_SOURCE_DIR}/../../../../.." ABSOLUTE)
add_compile_options("-ffile-prefix-map=${DOCKLET_ANDROID_ROOT}/=./")
foreach(option BUILD_SHARED_LIBS LLAMA_BUILD_COMMON LLAMA_BUILD_TESTS LLAMA_BUILD_TOOLS
        LLAMA_BUILD_EXAMPLES LLAMA_BUILD_SERVER LLAMA_BUILD_APP GGML_OPENMP GGML_NATIVE
        GGML_LLAMAFILE GGML_BACKEND_DL GGML_CPU_ALL_VARIANTS)
    set(${option} OFF CACHE BOOL "" FORCE)
endforeach()
set(GGML_CPU_ARM_ARCH armv8-a CACHE STRING "" FORCE)
add_subdirectory("${LLAMA_SOURCE}" llama EXCLUDE_FROM_ALL)
add_library(docklet_decision SHARED decision.cpp)
target_compile_features(docklet_decision PRIVATE cxx_std_17)
target_link_libraries(docklet_decision PRIVATE llama android log)
target_link_options(docklet_decision PRIVATE -Wl,--gc-sections -Wl,--exclude-libs,ALL -Wl,-z,max-page-size=16384)
