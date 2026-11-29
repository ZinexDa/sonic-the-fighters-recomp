# Sonic the Fighters (PC)

> [!IMPORTANT]
> This repository does not contain the contents or reversed code
> of Sonic the Fighters. It is up to you to supply your own
> legal copy of the game files and unpack them into the _unpacked
> folder. You may then generate the CPP code from the default.xex
> of your unpacked game.

> [!NOTE]
> I'm writing this late at night after seeing a few people
> request that I upload this code. Please note that these
> instructions may not be the most helpful, and I know that.
> I'm sorry if it's frustrating, just let me know if you 
> need help building. I'll come back and brush up this
> README soon.

This project utilizes the ReXGlue SDK to build a functioning
version of Sonic the Fighters for PC/Linux. You must still
use a controller plugged into your computer to play this, as 
I have not introduced any PC based input to the game. 

Also do not expect any online functionality to be working here
as it was with the XBLA edition. For now, this is a single
player port which requires the use of a controller plugged into
your PC.

## Getting Started

### Set up ReXGlue SDK

I cannot offer you all the steps in building ReXGlue. Please go
to their repository and read their instructions on getting the 
SDK built on your machine. 

I keep projects on my machine in the `~/src/` folder. This project expects
ReXGlue SDK to be an adjacent folder. I had RexGlue in `~/src/rexglue-sdk`
and I had this project at `~/src/stf-xbla`.

### Unpack your game

You must obtain your own copy of Sonic the Fighters for XBLA. Use a tool
such as wxPirs to unpack the contents into the `_unpacked` folder in this 
project. `stf_xbla_manifest.toml` references the folder `_unpacked`, so
you must unpack the game contents into that folder.

### Using ReXGlue

Follow the instructions provided by ReXGlue for performing code generation
and running a build. You must first run code generation, then you may
build the code. Be sure you are reading their instructions thoroughly. 
It's only two or three cmake commands you will need to run, but it helps
to read their wiki.

The most important part of what this project does is provide a working
`.toml` configuration found in `stf_xbla_manifest.toml` which details 
addresses of functions that must be converted from PPC instructions to
CPP equivalent code.

### Running the game

In this project is a `run.bat` files for Windows users. Before running
the game, you must copy `rexgpu-xenos.dll`, `rexgpu-xenosd.dll` and 
`rexgpu-xenosrd.dll` into the out folder containing `stf_xbla.exe`

If you are building for Windows, you would put those `.dll` files in 
the folder `out\build\win-amd64-debug`.

You can find those `.dll` files in your `rexglue-sdk` folder, wherever
you built and cloned that repository. Look in the folder
`rexglue-sdk\out\install\win-amd64\bin` where `rexglue-sdk` is the folder
you cloned ReXGlue into.

### A final note

I know these instructions are not complete. I'm writing this late at night
around 1:20AM. If you have any questions I'd be happy to help. Leave me
an issue in this repository and I'll try to help as best I can.

If enough people want to see how, I will make a YouTube video on how to 
go through the entire build process.
