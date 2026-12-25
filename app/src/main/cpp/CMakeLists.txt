# Builds the translation engine (llama.cpp) and our small bridge to it.
cmake_minimum_required(VERSION 3.22)
project(kotoba_llm LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Downloaded by scripts/fetch-deps.sh
set(LLAMA_DIR ${CMAKE_CURRENT_LIST_DIR}/../../../../third_party/llama.cpp)
add_subdirectory(${LLAMA_DIR} build-llama)

add_library(kotoba_llm SHARED kotoba_llm.cpp)
target_include_directories(kotoba_llm PRIVATE ${LLAMA_DIR}/include ${LLAMA_DIR}/ggml/include)
target_link_libraries(kotoba_llm llama ggml)
if(ANDROID)
    target_link_libraries(kotoba_llm log)
endif()
