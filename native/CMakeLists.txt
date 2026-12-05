cmake_minimum_required(VERSION 3.22.1)
project(pcgame_core LANGUAGES CXX)

add_library(pcgame_core SHARED
    src/pcgame_core.cpp
)

find_library(vulkan-lib vulkan)
if (NOT vulkan-lib)
    message(FATAL_ERROR "Android Vulkan loader library was not found in the NDK sysroot")
endif()

target_compile_features(pcgame_core PRIVATE cxx_std_17)
target_compile_options(pcgame_core PRIVATE -Wall -Wextra -Werror)
target_link_libraries(pcgame_core PRIVATE ${vulkan-lib})
