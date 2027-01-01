"""Annotate a verified Maker model PNG using the renderer's own orthographic projection."""
import argparse
import gzip
import hashlib
import io
import json
import math
import os
from pathlib import Path
import re
from zipfile import ZipFile, BadZipFile

import nbtlib
import numpy as np
from PIL import Image, ImageDraw, ImageFont, PngImagePlugin

from review_project import ARENA, NAMES, read_json, require, resource, scenes, source_chart, unique, verified_json

MIB = 1024**2
LIMITS = {"arena.json": MIB, "structure.schem": 256*MIB, "preview.png": 2*MIB, "LICENSE.txt": 16384}
CYAN, GOLD, INK, PAPER = "#57e3d1", "#ffbf66", "#0e192c", "#ecf5ff"


def load_scene(path):
    require(path.suffix.lower()==".rma" and not path.is_symlink() and 0<path.stat().st_size<=64*MIB,
            "请选择真实的 RMA v2 场景文件")
    with ZipFile(path) as z:
        require(len(set(z.namelist()))==len(z.namelist()) and
                {"arena.json","structure.schem"}<=set(z.namelist()) and
                all(i.filename in LIMITS and i.file_size<=LIMITS[i.filename] for i in z.infolist()),
                "场景包条目无效")
        info=json.loads(z.read("arena.json").decode("utf-8-sig"),object_pairs_hook=unique)
        raw=z.read("structure.schem")
    require(info["format"]=="rma" and info["version"]==2 and re.fullmatch(ARENA,info["id"]) and
            type(info["revision"]) is int and info["revision"]>0 and
            hashlib.sha256(raw).hexdigest()==info["structureHash"],"场景版本、标识或结构哈希不符")
    with gzip.GzipFile(fileobj=io.BytesIO(raw)) as src:
        binary=src.read(256*MIB+1)
    require(len(binary)<=256*MIB,"结构解压超限")
    root=nbtlib.File.parse(io.BytesIO(binary))
    size=tuple(info["size"][k] for k in ("width","height","length"))
    require(all(type(n) is int and 1<=n<=256 for n in size) and root["Version"]==2 and
            size==tuple(int(root[k]) for k in ("Width","Height","Length")),"结构版本或尺寸不符")
    anchor=tuple(info["anchor"][a] for a in "xyz")
    require(all(type(x) is int and 0<=x<n for x,n in zip(anchor,size)),"锚点超出结构")
    palette=sorted(root["Palette"], key=root["Palette"].get)
    require(palette and all(root["Palette"][p]==i for i,p in enumerate(palette)),"方块表无效")
    data=np.asarray(root["BlockData"],dtype=np.int8).view(np.uint8)
    count=math.prod(size)
    if len(data)==count and int(data.max())<128:
        blocks=data
    else:
        blocks=np.empty(count,dtype=np.uint32)
        shift=value=i=0
        for byte in data:
            byte=int(byte)
            require(shift<35 and i<count,"方块数据越界")
            value|=(byte&127)<<shift
            if byte<128:
                require(value<len(palette),"方块编号无效")
                blocks[i]=value
                i+=1
                value=shift=0
            else:
                shift+=7
        require(i==count and shift==0,"方块数据不完整")
    require(int(blocks.max())<len(palette),"方块表索引越界")
    w,h,l=size
    return info,anchor,palette,blocks.reshape(h,l,w)


def geometry(info,anchor,width,height):
    require(width in (1,3,5,7,9) and height in (3,4,5),"请指定 Maker 工作区实际列层")
    s,j=(info["stage"][k] for k in ("spawn","judge"))
    vals=[s[k] for k in ("x","y","z","yaw")]+[j[k] for k in "xyz"]
    require(all(type(x) in (float,int) and math.isfinite(x) for x in vals),"舞台坐标无效")
    depth=s["z"]-j["z"]
    require(s["yaw"]==180 and all(round(s[k])==s[k] for k in "xyz") and
            all(j[k]==s[k] for k in "xy") and .5<=depth<=64 and round(depth*2)==depth*2,
            "舞台与 Maker 居中半格设置不符，请先比对原始值和重开后的实值")
    # Maker adds (0,1,1) to RMA stage offsets. Block origin is its lower NW corner.
    offset=(anchor[0]+.5,anchor[1]+1,anchor[2]+1.5)
    pos=lambda p:tuple(float(p[k]+d) for k,d in zip("xyz",offset))
    return pos(s),pos(j),depth


def read_model(path,info):
    require(path.suffix.lower()==".png" and not path.is_symlink() and path.stat().st_size<=2*MIB,
            "需要真实渲染的 Maker PNG")
    meta=read_json(path.with_suffix(".json"))
    raw=path.read_bytes()
    require(meta["renderer"]=="Maker.SceneThumbRenderer" and meta["modelStates"]>0 and
            all(info[k]==meta[k] for k in ("id","revision","structureHash")) and
            hashlib.sha256(raw).hexdigest()==meta["pngSha256"],"缩略图与最终 RMA 或投影记录不匹配")
    require(meta["specialStates"]==0,"存在液体、方块实体或特殊渲染，改用客户端实景核实并标注")
    matrix=np.asarray(meta["matrix"],dtype=float).reshape(4,4).T
    require(np.isfinite(matrix).all() and np.allclose(matrix[3],(0,0,0,1)) and
            np.linalg.matrix_rank(matrix)==4,"无效的正交相机投影")
    w,h,l=(info["size"][k] for k in ("width","height","length"))
    require(np.allclose(project(matrix,(w/2,h/2,l/2)),(400,225),atol=.05) and
            all(0<=u<=800 and 0<=v<=450 for x in (0,w) for y in (0,h) for z in (0,l)
                for u,v in [project(matrix,(x,y,z))]),"模型构图与场景尺寸不符")
    with Image.open(io.BytesIO(raw)) as source:
        require(source.format=="PNG" and source.size==tuple(meta["pixels"])==(800,450),
                "请使用未裁剪的原生 800×450 图和同次投影")
        image=source.convert("RGB")
    bg=image.getpixel((0,0))
    require(any(lo!=hi for lo,hi in image.getextrema()),"模型渲染为空")
    return image,matrix,meta,bg


def project(matrix,point):
    x,y,_,_=matrix @ np.array((*point,1.))
    return (x+1)*400,(1-y)*225


def draw_scene(info,anchor,palette,blocks,width,height,font,model=None):
    s,j,depth=geometry(info,anchor,width,height)
    sx,sy,sz=s
    jz=j[2]
    h,l,w=blocks.shape
    scale=2
    im=Image.new("RGB",(1280*scale,760*scale),INK)
    d=ImageDraw.Draw(im,"RGBA")
    def pt(x,y):
        return round(scale*x),round(scale*y)
    def line(points,color,n=2):
        d.line([pt(*p) for p in points],fill=color,width=scale*n,joint="curve")
    def label(x,y,t,size,color=PAPER,align="lm",limit=1000):
        face=ImageFont.truetype(str(font),size*scale)
        if face.getlength(t)>limit*scale:
            while t and face.getlength(t+"…")>limit*scale:
                t=t[:-1]
            t+="…"
        d.text(pt(x,y),t,font=face,fill=color,anchor=align)
    def badge(p,t,color):
        x,y=p
        d.ellipse([pt(x-16,y-16),pt(x+16,y+16)],fill=color,outline=INK,width=4)
        label(x,y-1,t,20,INK,"mm")
    def arrow(a,b,color):
        x,y=b
        phi=math.atan2(y-a[1],x-a[0])
        line((a,b),color,3)
        line([(x-13*math.cos(phi+i),y-13*math.sin(phi+i)) if i else b for i in (-.48,0,.48)],color,3)
    plane=lambda i,k:(sx-width*.5+i,sy+k,jz)
    if model:
        native,matrix,source,bg=model
        def uv(x,y,z):
            return project(matrix,(x,y,z))
        bounds=[uv(x,y,z) for x in (0,w) for y in (0,h) for z in (0,l)]
    else:
        # Pure grid only for internal coordinate tests. No substitute block models.
        def uv(x,y,z):
            return x-.65*z,.35*x+.45*z-y
        bounds=[]
    bounds.extend(uv(*plane(i,k)) for i in (0,width) for k in (0,height))
    bounds.append(uv(*s))
    a,b=zip(*bounds)
    mag=min(715/(max(a)-min(a)),486/(max(b)-min(b)))
    origin=(415-(max(a)+min(a))/2*mag,380-(max(b)+min(b))/2*mag)
    def proj(x,y,z):
        u,v=uv(x,y,z)
        return origin[0]+u*mag,origin[1]+v*mag
    title="真实模型" if model else "仅坐标校验 · 未渲染"
    label(46,52,info["name"],34,limit=590)
    label(1230,51,f"{title}    /    修订 {info['revision']}    /    {width} 列 × {height} 层",22,PAPER,"rm")
    line([(46,98),(1234,98)],"#35465b",1)
    line([(814,123),(814,652)],"#35465b",1)
    if model:
        # Render and overlay share the identical affine placement, even if the grid extends beyond the PNG.
        x0,y0=pt(24,113)
        tile=native.transform(pt(776,542),Image.Transform.AFFINE,
                (1/(scale*mag),0,(x0/scale-origin[0])/mag,0,1/(scale*mag),(y0/scale-origin[1])/mag),
                Image.Resampling.BICUBIC,fillcolor=bg)
        im.paste(tile,(x0,y0))
    rect=[proj(*plane(i,k)) for i,k in ((0,0),(width,0),(width,height),(0,height))]
    d.polygon([pt(*p) for p in rect],fill=(49,225,202,54))
    line(rect+[rect[0]],CYAN,3)
    for i in range(1,width):
        line([proj(*plane(i,k)) for k in (0,height)],CYAN,1)
    for k in range(1,height):
        line([proj(*plane(i,k)) for i in (0,width)],CYAN,1)
    ps,pj=proj(*s),proj(*j)
    line([ps,pj],GOLD)
    badge(ps,"S",GOLD)
    if math.dist(ps,pj)>34:
        badge(pj,"J",CYAN)
    label(855,144,"俯视定位",24)
    label(1226,144,"上方为 −Z",17,"#a4b6cd","rm")
    # Uniform scale on the local plan. The arrow behind the grid shows normal travel.
    ratio=min(292/width,142/depth)
    cx,cz=1037,246
    span=width*ratio*.5
    foot=cz+depth*ratio
    arrow((cx,177),(cx,219),CYAN)
    label(cx+22,195,"常规来音",16,CYAN)
    line([(cx-span,cz),(cx+span,cz)],CYAN,4)
    line([(cx,cz),(cx,foot)],GOLD,2)
    if foot-cz>60:
        arrow((cx,foot-16),(cx,cz+21),GOLD)
    line([(cx-span,cz),(cx-span,cz-8)],CYAN,3)
    line([(cx+span,cz),(cx+span,cz-8)],CYAN,3)
    badge((cx,cz),"J",CYAN)
    if foot-cz<35:
        line([(cx,foot),(cx+60,foot)],GOLD)
        badge((cx+60,foot),"S",GOLD)
    else:
        badge((cx,foot),"S",GOLD)
    label(855,437,"S   初始站位",23,GOLD)
    label(1227,437,"朝向 −Z",18,GOLD,"rm")
    label(855,488,"J   判定面",23,CYAN)
    label(1227,488,"标记底边中点",18,CYAN,"rm")
    line([(855,528),(1233,528)],"#35465b",1)
    label(855,570,"判定距离",21)
    label(1227,570,f"{depth:g} 格",26,PAPER,"rm")
    label(855,619,"结构宽 × 高 × 长",18,"#a4b6cd")
    label(1227,619,f"{w} × {h} × {l}",19,PAPER,"rm")
    line([(46,670),(1234,670)],"#35465b",1)
    label(46,713,info["id"]+"   /   "+info["structureHash"][:12],17,"#a4b6cd")
    caption=f"Maker {source['version']}  ·  原生模型渲染  ·  静态网格" if model else "无模型  ·  仅供坐标测试"
    label(1234,713,caption,17,"#a4b6cd","rm")
    return im.resize((1280,760),Image.Resampling.LANCZOS)


def bound_grid(chart,path,info):
    require(chart.name in NAMES and not chart.is_symlink(),"只接受确认过的 WD、NR 或 ED 难度文件")
    base=chart.resolve(strict=True).parent
    rmcc=read_json(chart)
    index=read_json(resource(base,"maker/project.json"))
    key=chart.stem
    entry=index["difficulties"][key]
    require(entry["chart"]==chart.name and entry["workspace"]==f"maker/{key}/workspace.json","难度索引不符")
    workspace=resource(base,entry["workspace"])
    source=None
    if index.get("formatVersion")==2:
        source=source_chart(base,key,entry)
        ws=verified_json(workspace,entry["sections"]["workspace"])
        require((source["laneCount"],source["trackHeight"])==(ws["trackWidth"],ws["trackHeight"]),
                "编辑源与缩略图网格不一致")
    else:
        ws=read_json(workspace)
    require(ws["difficulty"]==key and ws["section"]=="workspace","工作区不符")
    scenes(base,index,rmcc,source)
    ref=next((r for r in rmcc["meta"].get("arenaRefs",[]) if r["ref"]==info["id"]),None)
    require(ref and ref["revision"]==info["revision"] and ref["structureHash"]==info["structureHash"]
            and resource(base,ref["file"])==path.resolve(strict=True),"场景与当前难度未绑定或版本不符")
    return ws["trackWidth"],ws["trackHeight"]


def render(path,out,width,height,font,chart=None,model_path=None):
    require(out.suffix.lower()==".png" and not out.is_symlink(),"需要新的 PNG 输出路径")
    scene=load_scene(path)
    info,anchor=scene[:2]
    if chart is not None:
        require(width is None and height is None,"指定难度后由工程提供网格，请移除手动列层")
        width,height=bound_grid(chart,path,info)
    require(type(width) is int and type(height) is int,"需要完整工程难度或单独指定列层")
    s,j,depth=geometry(info,anchor,width,height)
    model=read_model(model_path,info) if model_path else None
    im=draw_scene(*scene,width,height,font,model)
    record=dict(id=info["id"],revision=info["revision"],structureHash=info["structureHash"],
                grid=[width,height],spawn=s,judge=j,depth=depth,frame="Maker relative to structure minimum")
    record["renderer"]=model[2]["renderer"] if model else "coordinates-only"
    if model:
        record["pngSha256"]=model[2]["pngSha256"]
    meta=PngImagePlugin.PngInfo()
    meta.add_text("stage",json.dumps(record))
    buf=io.BytesIO()
    im.save(buf,format="PNG",pnginfo=meta)
    with out.open("xb") as target:
        target.write(buf.getvalue())
    return record


if __name__=="__main__":
    ap=argparse.ArgumentParser(description=__doc__)
    ap.add_argument("rma",type=Path)
    ap.add_argument("png",type=Path)
    ap.add_argument("--model",type=Path,required=True,help="原生渲染 PNG 和同名 JSON 投影记录")
    ap.add_argument("--chart",type=Path,help="指定已确认的 Maker 导出难度，读取实际网格并核对绑定")
    ap.add_argument("--width",type=int)
    ap.add_argument("--height",type=int)
    ap.add_argument("--font",type=Path,default=Path(os.environ.get("WINDIR","."))/"Fonts/msyh.ttc")
    args=ap.parse_args()
    try:
        print(json.dumps(render(args.rma,args.png,args.width,args.height,args.font,args.chart,args.model)))
    except (ValueError,KeyError,OSError,TypeError,IndexError,OverflowError,BadZipFile,EOFError) as exc:
        ap.error(str(exc))
