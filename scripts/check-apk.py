"""Reject asset-only APKs, placeholder native libraries, wrong ABI or non-PIE executables."""
import sys, struct, zipfile
from pathlib import Path

def check(path):
    with zipfile.ZipFile(path) as z:
        if z.testzip() is not None: raise ValueError('Bad ZIP CRC')
        for name in ('classes.dex','assets/hls.min.js','AndroidManifest.xml','assets/admin.html','assets/hls-LICENSE.txt','assets/licenses/ffmpeg.txt'):
            if z.getinfo(name).file_size < 20: raise ValueError('Missing/empty '+name)
        for abi,bits,machine,interp in [('armeabi-v7a',1,40,b'/system/bin/linker\0'),('arm64-v8a',2,183,b'/system/bin/linker64\0')]:
            data=z.read('lib/'+abi+'/libffmpeg.so'); eh=data[:64]
            if len(data)<64 or not any(eh[24:28 if bits==1 else 32]): raise ValueError('Missing ELF entry point for '+abi)
            if eh[:6]!=b'\x7fELF'+bytes([bits,1]) or struct.unpack_from('<HH',eh,16)!=(3,machine): raise ValueError('Wrong ELF type or ABI: '+abi)
            if bits==1: phoff=struct.unpack_from('<I',eh,28)[0]; length,count=struct.unpack_from('<HH',eh,42)
            else: phoff=struct.unpack_from('<Q',eh,32)[0]; length,count=struct.unpack_from('<HH',eh,54)
            found=False; loads=0
            for i in range(count):
                off=phoff+i*length
                kind=struct.unpack_from('<I',data,off)[0]
                if kind==1:
                    loads+=1
                    alignment=struct.unpack_from('<I' if bits==1 else '<Q',data,off+(28 if bits==1 else 48))[0]
                    if alignment<16384: raise ValueError('FFmpeg LOAD segment is not aligned for 16 KiB pages: '+abi)
                if kind!=3: continue
                pathoff=struct.unpack_from('<I' if bits==1 else '<Q', data,off+(4 if bits==1 else 8))[0];found |= data[pathoff:pathoff+len(interp)]==interp
            if loads==0 or not found: raise ValueError('Missing Android executable interpreter for '+abi)
    print('APK inventory and both Android ELF PIE interpreters verified:',Path(path).name)
if __name__=='__main__': check(sys.argv[1])
