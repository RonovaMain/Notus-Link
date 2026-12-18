cmake_minimum_required(VERSION 3.24)
project(notus_whisper C CXX)

include(FetchContent)

# Built twice by the Gradle modules :whisper and :whisper-fast (WHISPER_LIB names the result).
# Everything is linked statically with hidden symbols, so it never clashes with the ggml of llama.cpp.
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
foreach(opt WHISPER_BUILD_TESTS WHISPER_BUILD_EXAMPLES WHISPER_BUILD_SERVER GGML_NATIVE GGML_OPENMP GGML_LLAMAFILE)
    set(${opt} OFF CACHE BOOL "" FORCE)
endforeach()

FetchContent_Declare(whisper
    URL https://github.com/ggml-org/whisper.cpp/archive/refs/tags/v1.9.6.tar.gz
    DOWNLOAD_EXTRACT_TIMESTAMP TRUE)
FetchContent_MakeAvailable(whisper)

add_library(${WHISPER_LIB} SHARED whisper_jni.cpp)
target_compile_features(${WHISPER_LIB} PRIVATE cxx_std_17)
target_link_libraries(${WHISPER_LIB} PRIVATE whisper android log)
target_link_options(${WHISPER_LIB} PRIVATE -Wl,--exclude-libs,ALL -Wl,-Bsymbolic)
