cmake_minimum_required(VERSION 3.22.1)

project("visionmate_native" C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Preserve Android Gradle Plugin's JNI output directory before llama.cpp overrides it
set(AGP_LIBRARY_OUTPUT_DIRECTORY "${CMAKE_LIBRARY_OUTPUT_DIRECTORY}")

# Align all native shared and module libraries to 16 KB ELF boundaries (Android 15+ requirement)
set(CMAKE_SHARED_LINKER_FLAGS "${CMAKE_SHARED_LINKER_FLAGS} -Wl,-z,max-page-size=16384")
set(CMAKE_MODULE_LINKER_FLAGS "${CMAKE_MODULE_LINKER_FLAGS} -Wl,-z,max-page-size=16384")

# Match the verified Phase 0 POCO X4 Pro 5G build flags
set(BUILD_SHARED_LIBS ON CACHE BOOL "" FORCE)
set(LLAMA_BUILD_COMMON ON CACHE BOOL "" FORCE)
set(LLAMA_BUILD_MTMD ON CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_APP OFF CACHE BOOL "" FORCE)
set(LLAMA_CURL OFF CACHE BOOL "" FORCE)
set(LLAMA_OPENSSL OFF CACHE BOOL "" FORCE)
set(LLAMA_SUBPROCESS OFF CACHE BOOL "" FORCE)
set(GGML_BACKEND_DL ON CACHE BOOL "" FORCE)
set(GGML_CPU_ALL_VARIANTS ON CACHE BOOL "" FORCE)
set(GGML_CPU_KLEIDIAI ON CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)

add_subdirectory("${CMAKE_CURRENT_LIST_DIR}/llama.cpp" "${CMAKE_CURRENT_BINARY_DIR}/llama_build")

add_library(visionmate_native SHARED
    "${CMAKE_CURRENT_LIST_DIR}/llama_jni.cpp"
)

target_compile_options(visionmate_native PRIVATE
    -O3
    -fexceptions
    -frtti
)

target_include_directories(visionmate_native PRIVATE
    "${CMAKE_CURRENT_LIST_DIR}"
    "${CMAKE_CURRENT_LIST_DIR}/llama.cpp/include"
    "${CMAKE_CURRENT_LIST_DIR}/llama.cpp/ggml/include"
    "${CMAKE_CURRENT_LIST_DIR}/llama.cpp/common"
    "${CMAKE_CURRENT_LIST_DIR}/llama.cpp/tools/mtmd"
)

target_link_libraries(visionmate_native PRIVATE
    llama
    mtmd
    llama-common
    ggml
    ggml-base
    android
    log
)

# Ensure llama.cpp shared libraries and dynamic CPU backend variants are placed in AGP's jniLibs dir
if(AGP_LIBRARY_OUTPUT_DIRECTORY)
    foreach(_llama_target
        ggml
        ggml-base
        llama
        mtmd
        llama-common
        ggml-cpu-android_armv8.0_1
        ggml-cpu-android_armv8.2_1
        ggml-cpu-android_armv8.2_2
        ggml-cpu-android_armv8.6_1
        ggml-cpu-android_armv9.0_1
        ggml-cpu-android_armv9.2_1
        ggml-cpu-android_armv9.2_2
    )
        if(TARGET "${_llama_target}")
            set_target_properties("${_llama_target}" PROPERTIES
                LIBRARY_OUTPUT_DIRECTORY "${AGP_LIBRARY_OUTPUT_DIRECTORY}"
            )
        endif()
    endforeach()
endif()

# Guarantee all dynamic CPU backend variants are built alongside visionmate_native
foreach(_cpu_variant
    ggml-cpu-android_armv8.0_1
    ggml-cpu-android_armv8.2_1
    ggml-cpu-android_armv8.2_2
    ggml-cpu-android_armv8.6_1
    ggml-cpu-android_armv9.0_1
    ggml-cpu-android_armv9.2_1
    ggml-cpu-android_armv9.2_2
)
    if(TARGET "${_cpu_variant}")
        add_dependencies(visionmate_native "${_cpu_variant}")
    endif()
endforeach()
