cmake_minimum_required(VERSION 3.22.1)
project(koto_llama LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

option(KOTO_ENABLE_VULKAN "Enable experimental Vulkan backend for Adreno GPUs" OFF)

# Locate llama.cpp sources (cloned by CI or vendored locally into app/src/main/cpp/llama.cpp)
set(LLAMA_SRC_DIR "${CMAKE_CURRENT_SOURCE_DIR}/llama.cpp")

if(EXISTS "${LLAMA_SRC_DIR}/CMakeLists.txt")
    message(STATUS "Koto NDK: building real llama.cpp from ${LLAMA_SRC_DIR}")

    set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
    set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
    set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
    set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
    set(LLAMA_BUILD_COMMON OFF CACHE BOOL "" FORCE)
    set(LLAMA_CURL OFF CACHE BOOL "" FORCE)
    set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
    set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
    set(GGML_LLAMAFILE OFF CACHE BOOL "" FORCE)
    set(GGML_CPU ON CACHE BOOL "" FORCE)

    if(ANDROID_ABI STREQUAL "arm64-v8a")
        # Baseline ARMv8.2-A with NEON + DotProd + FP16: fast on Snapdragon 8 Gen 2 (OnePlus Ace 3)
        # while remaining compatible with modern ARM64 Android phones.
        set(CMAKE_C_FLAGS_RELEASE "${CMAKE_C_FLAGS_RELEASE} -O3 -DNDEBUG")
        set(CMAKE_CXX_FLAGS_RELEASE "${CMAKE_CXX_FLAGS_RELEASE} -O3 -DNDEBUG")
    endif()

    set(KOTO_VULKAN_ACTIVE OFF)
    if(KOTO_ENABLE_VULKAN)
        find_package(Vulkan QUIET)
        find_program(GLSLC_EXECUTABLE glslc)
        if(Vulkan_FOUND AND GLSLC_EXECUTABLE)
            message(STATUS "Koto NDK: experimental Vulkan backend enabled (glslc=${GLSLC_EXECUTABLE})")
            set(GGML_VULKAN ON CACHE BOOL "" FORCE)
            set(KOTO_VULKAN_ACTIVE ON)
        else()
            message(WARNING "Koto NDK: Vulkan requested but Vulkan SDK or glslc not found — falling back to CPU.")
            set(GGML_VULKAN OFF CACHE BOOL "" FORCE)
        endif()
    else()
        set(GGML_VULKAN OFF CACHE BOOL "" FORCE)
    endif()

    add_subdirectory("${LLAMA_SRC_DIR}" "${CMAKE_CURRENT_BINARY_DIR}/llama_build" EXCLUDE_FROM_ALL)

    add_library(koto_llama SHARED koto_llama_jni.cpp)
    target_include_directories(koto_llama PRIVATE
        "${LLAMA_SRC_DIR}/include"
        "${LLAMA_SRC_DIR}/ggml/include"
    )
    target_compile_definitions(koto_llama PRIVATE
        KOTO_HAS_LLAMA_CPP=1
        $<$<BOOL:${KOTO_VULKAN_ACTIVE}>:KOTO_HAS_VULKAN=1>
        $<$<NOT:$<BOOL:${KOTO_VULKAN_ACTIVE}>>:KOTO_HAS_VULKAN=0>
    )
    target_link_libraries(koto_llama PRIVATE llama log android)
    if(KOTO_VULKAN_ACTIVE)
        target_link_libraries(koto_llama PRIVATE vulkan)
    endif()
else()
    message(WARNING "Koto NDK: llama.cpp directory missing at ${LLAMA_SRC_DIR}. Building diagnostics-only JNI shell (clone ggml-org/llama.cpp tag b4900 to enable local inference).")
    add_library(koto_llama SHARED koto_llama_jni.cpp)
    target_compile_definitions(koto_llama PRIVATE
        KOTO_HAS_LLAMA_CPP=0
        KOTO_HAS_VULKAN=0
    )
    target_link_libraries(koto_llama PRIVATE log android)
endif()

# Enforce 16KB page-size alignment compatibility for Android 15+/16 devices (incl. OnePlus Ace 3)
target_link_options(koto_llama PRIVATE "-Wl,-z,max-page-size=16384")
