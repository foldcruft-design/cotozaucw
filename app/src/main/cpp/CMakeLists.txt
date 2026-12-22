cmake_minimum_required(VERSION 3.22.1)
project(koto_llama LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

set(KOTO_LLAMA_TAG "b5401" CACHE STRING "Pinned ggml-org/llama.cpp release tag")
option(KOTO_ENABLE_VULKAN "Enable experimental Vulkan backend for Adreno GPUs" OFF)
option(KOTO_ALLOW_NO_LLAMA "Allow building JNI diagnostics shell without llama.cpp (forbidden for release/CI APKs)" OFF)

# Locate llama.cpp sources (cloned by CI or vendored locally into app/src/main/cpp/llama.cpp)
set(LLAMA_SRC_DIR "${CMAKE_CURRENT_SOURCE_DIR}/llama.cpp")

if(EXISTS "${LLAMA_SRC_DIR}/CMakeLists.txt" AND EXISTS "${LLAMA_SRC_DIR}/include/llama.h")
    message(STATUS "Koto NDK: building real llama.cpp (${KOTO_LLAMA_TAG}) from ${LLAMA_SRC_DIR}")

    # Inspect actual cloned llama.h so b5401+ API transitions are detected accurately at configure time.
    file(READ "${LLAMA_SRC_DIR}/include/llama.h" _KOTO_LLAMA_H_CONTENT)

    set(KOTO_LLAMA_HAS_MEMORY_CLEAR 0)
    if(_KOTO_LLAMA_H_CONTENT MATCHES "llama_memory_clear")
        set(KOTO_LLAMA_HAS_MEMORY_CLEAR 1)
    endif()

    set(KOTO_LLAMA_HAS_KV_SELF_CLEAR 0)
    if(_KOTO_LLAMA_H_CONTENT MATCHES "llama_kv_self_clear")
        set(KOTO_LLAMA_HAS_KV_SELF_CLEAR 1)
    endif()

    set(KOTO_LLAMA_HAS_MODEL_CHAT_TEMPLATE 0)
    if(_KOTO_LLAMA_H_CONTENT MATCHES "llama_model_chat_template")
        set(KOTO_LLAMA_HAS_MODEL_CHAT_TEMPLATE 1)
    endif()

    set(KOTO_LLAMA_HAS_META_VAL_STR 0)
    if(_KOTO_LLAMA_H_CONTENT MATCHES "llama_model_meta_val_str")
        set(KOTO_LLAMA_HAS_META_VAL_STR 1)
    endif()

    set(KOTO_LLAMA_HAS_PENALTIES 0)
    if(_KOTO_LLAMA_H_CONTENT MATCHES "llama_sampler_init_penalties")
        set(KOTO_LLAMA_HAS_PENALTIES 1)
    endif()

    message(STATUS "Koto NDK API flags: mem_clear=${KOTO_LLAMA_HAS_MEMORY_CLEAR} kv_self_clear=${KOTO_LLAMA_HAS_KV_SELF_CLEAR} model_tmpl=${KOTO_LLAMA_HAS_MODEL_CHAT_TEMPLATE} meta_str=${KOTO_LLAMA_HAS_META_VAL_STR} penalties=${KOTO_LLAMA_HAS_PENALTIES}")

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
        KOTO_LLAMA_TAG="${KOTO_LLAMA_TAG}"
        KOTO_LLAMA_HAS_MEMORY_CLEAR=${KOTO_LLAMA_HAS_MEMORY_CLEAR}
        KOTO_LLAMA_HAS_KV_SELF_CLEAR=${KOTO_LLAMA_HAS_KV_SELF_CLEAR}
        KOTO_LLAMA_HAS_MODEL_CHAT_TEMPLATE=${KOTO_LLAMA_HAS_MODEL_CHAT_TEMPLATE}
        KOTO_LLAMA_HAS_META_VAL_STR=${KOTO_LLAMA_HAS_META_VAL_STR}
        KOTO_LLAMA_HAS_PENALTIES=${KOTO_LLAMA_HAS_PENALTIES}
        $<$<BOOL:${KOTO_VULKAN_ACTIVE}>:KOTO_HAS_VULKAN=1>
        $<$<NOT:$<BOOL:${KOTO_VULKAN_ACTIVE}>>:KOTO_HAS_VULKAN=0>
    )
    target_link_libraries(koto_llama PRIVATE llama log android)
    if(KOTO_VULKAN_ACTIVE)
        target_link_libraries(koto_llama PRIVATE vulkan)
    endif()
elseif(KOTO_ALLOW_NO_LLAMA)
    message(WARNING "Koto NDK: KOTO_ALLOW_NO_LLAMA=ON — building diagnostics-only JNI shell (NOT suitable for production APK).")
    add_library(koto_llama SHARED koto_llama_jni.cpp)
    target_compile_definitions(koto_llama PRIVATE
        KOTO_HAS_LLAMA_CPP=0
        KOTO_HAS_VULKAN=0
        KOTO_LLAMA_TAG="${KOTO_LLAMA_TAG}"
    )
    target_link_libraries(koto_llama PRIVATE log android)
else()
    message(FATAL_ERROR
        "Koto NDK: llama.cpp sources missing at ${LLAMA_SRC_DIR}. "
        "Building an APK with a non-functional JNI stub is forbidden. "
        "Clone ggml-org/llama.cpp tag ${KOTO_LLAMA_TAG} into app/src/main/cpp/llama.cpp "
        "(or pass -DKOTO_ALLOW_NO_LLAMA=ON strictly for local host diagnostics)."
    )
endif()

# Enforce 16KB page-size alignment compatibility for Android 15+/16 devices (incl. OnePlus Ace 3)
target_link_options(koto_llama PRIVATE "-Wl,-z,max-page-size=16384")
