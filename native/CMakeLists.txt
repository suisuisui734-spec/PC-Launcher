cmake_minimum_required(VERSION 3.22.1)
project(pcgame_core LANGUAGES CXX)

add_library(pcgame_core SHARED
    src/pcgame_core.cpp
)

target_compile_features(pcgame_core PRIVATE cxx_std_17)
target_compile_options(pcgame_core PRIVATE -Wall -Wextra -Werror)
