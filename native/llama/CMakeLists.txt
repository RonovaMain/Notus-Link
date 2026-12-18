cmake_minimum_required(VERSION 3.24)
project(notus_llama C CXX)

include(FetchContent)

# Gradle expects every library here; llama.cpp would otherwise put its own into a folder that is not packaged.
set(APK_LIB_DIR ${CMAKE_LIBRARY_OUTPUT_DIRECTORY})

# llama.cpp is downloaded at a pinned release during the build, so the repository stays small.
set(BUILD_SHARED_LIBS ON CACHE BOOL "" FORCE)
foreach(opt LLAMA_BUILD_COMMON LLAMA_BUILD_TESTS LLAMA_BUILD_TOOLS LLAMA_BUILD_EXAMPLES LLAMA_BUILD_SERVER
            LLAMA_BUILD_APP LLAMA_BUILD_UI LLAMA_OPENSSL GGML_NATIVE GGML_OPENMP GGML_LLAMAFILE)
    set(${opt} OFF CACHE BOOL "" FORCE)
endforeach()
# One CPU library per ARM feature level; the best one for this phone is picked at runtime.
set(GGML_BACKEND_DL ON CACHE BOOL "" FORCE)
set(GGML_CPU_ALL_VARIANTS ON CACHE BOOL "" FORCE)

FetchContent_Declare(llama
    URL https://github.com/ggml-org/llama.cpp/archive/refs/tags/v1.0.0.tar.gz
    DOWNLOAD_EXTRACT_TIMESTAMP TRUE)
FetchContent_MakeAvailable(llama)

function(move_to_apk dir)
    get_property(targets DIRECTORY ${dir} PROPERTY BUILDSYSTEM_TARGETS)
    foreach(target ${targets})
        get_target_property(type ${target} TYPE)
        if(type STREQUAL "SHARED_LIBRARY" OR type STREQUAL "MODULE_LIBRARY")
            set_target_properties(${target} PROPERTIES LIBRARY_OUTPUT_DIRECTORY ${APK_LIB_DIR})
        endif()
    endforeach()
    get_property(subdirs DIRECTORY ${dir} PROPERTY SUBDIRECTORIES)
    foreach(subdir ${subdirs})
        move_to_apk(${subdir})
    endforeach()
endfunction()
if(APK_LIB_DIR)
    move_to_apk(${llama_SOURCE_DIR})
endif()

add_library(notus_llama SHARED llama_jni.cpp)
target_compile_features(notus_llama PRIVATE cxx_std_17)
target_link_libraries(notus_llama PRIVATE llama ggml log)
