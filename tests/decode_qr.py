"""Independent test-only libzbar QR decoder, no app runtime dependency."""
from ctypes import CDLL,POINTER,c_int,c_uint,c_void_p,c_ulong,c_char_p,create_string_buffer,string_at
from ctypes.util import find_library
from pathlib import Path

def verify(pgm:Path,expected:Path):
    fmt,w_h,maxval,data=pgm.read_bytes().split(b"\n",3)
    w,h=map(int,w_h.split())
    assert fmt==b"P5" and maxval==b"255" and 1<=w<=2000 and w==h and len(data)==w*h
    path=find_library("zbar")
    if not path:raise RuntimeError("Independent libzbar decoder required")
    z=CDLL(path)
    def bind(name,restype,*argtypes):
        f=getattr(z,name);f.restype=restype;f.argtypes=list(argtypes);return f
    scanner=bind("zbar_image_scanner_create",c_void_p)()
    image=bind("zbar_image_create",c_void_p)()
    if not scanner or not image:raise RuntimeError("Decoder setup failed")
    try:
        bind("zbar_image_set_format",None,c_void_p,c_ulong)(image,int.from_bytes(b"Y800","little"))
        bind("zbar_image_set_size",None,c_void_p,c_uint,c_uint)(image,w,h)
        buf=create_string_buffer(data)
        bind("zbar_image_set_data",None,c_void_p,c_void_p,c_ulong,c_void_p)(image,buf,len(data),None)
        assert bind("zbar_scan_image",c_int,c_void_p,c_void_p)(scanner,image)==1
        symbol=bind("zbar_image_first_symbol",c_void_p,c_void_p)(image)
        assert symbol and bind("zbar_symbol_get_type",c_int,c_void_p)(symbol)==64
        n=bind("zbar_symbol_get_data_length",c_uint,c_void_p)(symbol)
        raw=string_at(bind("zbar_symbol_get_data",c_void_p,c_void_p)(symbol),n)
        assert raw==expected.read_bytes(),"Independent QR decode mismatch"
    finally:
        bind("zbar_image_destroy",None,c_void_p)(image)
        bind("zbar_image_scanner_destroy",None,c_void_p)(scanner)
