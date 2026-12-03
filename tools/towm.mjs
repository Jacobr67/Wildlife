// glTF (.glb, meshopt/quantized/KTX2) -> Wildlife binary model (.wm) + raw KTX2 textures.
// Usage: node towm.mjs in.glb out.wm texPrefix   (writes texPrefix-color.ktx2, -normal.ktx2, -mr.ktx2 when present)
import {NodeIO} from '@gltf-transform/core';
import {ALL_EXTENSIONS} from '@gltf-transform/extensions';
import {MeshoptDecoder} from 'meshoptimizer';
import fs from 'fs';
await MeshoptDecoder.ready;
const io=new NodeIO().registerExtensions(ALL_EXTENSIONS).registerDependencies({'meshopt.decoder':MeshoptDecoder});
const [,,inp,out,texPrefix]=process.argv;
const doc=await io.read(inp), root=doc.getRoot();
const nodes=root.listNodes(); const idx=new Map(nodes.map((n,i)=>[n,i]));
const parent=new Array(nodes.length).fill(-1);
for(const n of nodes) for(const c of n.listChildren()) parent[idx.get(c)]=idx.get(n);
const mesh=root.listMeshes()[0]; const prims=mesh.listPrimitives(); if(prims.length!==1) throw new Error('prims '+prims.length);
const prim=prims[0];
const skinNode=nodes.find(n=>n.getMesh()===mesh); const skin=skinNode.getSkin(); if(!skin) throw new Error('no skin');
const A=s=>prim.getAttribute(s);
const pos=A('POSITION'),nor=A('NORMAL'),uv=A('TEXCOORD_0'),ji=A('JOINTS_0'),wt=A('WEIGHTS_0'),col=A('COLOR_0');
const n=pos.getCount(); const FPV=20; const V=new Float32Array(n*FPV);
let minx=1e9,maxx=-1e9;
for(let v=0;v<n;v++){
  const o=v*FPV; const p=pos.getElement(v,[]),q=nor.getElement(v,[]),t=uv.getElement(v,[]),j=ji.getElement(v,[]),w=wt.getElement(v,[]);
  const c=col?col.getElement(v,[]):[1,1,1,1];
  V.set([p[0],p[1],p[2]],o); const ql=Math.hypot(q[0],q[1],q[2])||1; V.set([q[0]/ql,q[1]/ql,q[2]/ql],o+3); V.set([t[0],t[1]],o+6);
  const ws=w[0]+w[1]+w[2]+w[3]||1; V.set([j[0],j[1],j[2],j[3]],o+8); V.set([w[0]/ws,w[1]/ws,w[2]/ws,w[3]/ws],o+12);
  V.set([c[0],c[1],c[2],c.length>3?c[3]:1],o+16);
}
const I=Uint32Array.from(prim.getIndices().getArray());
const joints=skin.listJoints().map(j=>idx.get(j)); const ibm=skin.getInverseBindMatrices();
// writer
const parts=[]; const buf=(b)=>parts.push(Buffer.from(b.buffer,b.byteOffset,b.byteLength));
const i32=(...a)=>buf(Int32Array.from(a)); const f32=(...a)=>buf(Float32Array.from(a));
const str=s=>{const b=Buffer.from(s,'utf8'); i32(b.length); parts.push(b);};
parts.push(Buffer.from('WM02'));
i32(n,I.length,FPV,col?1:0); buf(V); buf(I);
i32(nodes.length);
for(let k=0;k<nodes.length;k++){const nd=nodes[k]; i32(parent[k]); f32(...nd.getTranslation(),...nd.getRotation(),...nd.getScale()); str(nd.getName()||('n'+k));}
i32(joints.length); i32(...joints); for(let k=0;k<joints.length;k++) f32(...ibm.getElement(k,[]));
const anims=root.listAnimations(); i32(anims.length);
for(const a of anims){
  const chs=a.listChannels(); let dur=0; for(const ch of chs){const t=ch.getSampler().getInput().getArray(); dur=Math.max(dur,t[t.length-1]);}
  str(a.getName()); f32(dur); i32(chs.length);
  for(const ch of chs){const s=ch.getSampler(); const path=ch.getTargetPath(); const tin=s.getInput().getArray(); const o=s.getOutput();
    const pc={translation:0,rotation:1,scale:2}[path]; if(pc===undefined) throw new Error('path '+path);
    const interp=s.getInterpolation(); if(interp==='CUBICSPLINE') throw new Error('cubic');
    i32(idx.get(ch.getTargetNode()),pc,interp==='STEP'?1:0,tin.length); f32(...tin);
    const w=pc===1?4:3; const vals=[]; for(let k=0;k<tin.length;k++){const e=o.getElement(k,[]); for(let c=0;c<w;c++) vals.push(e[c]);} f32(...vals);}
}
fs.writeFileSync(out,Buffer.concat(parts));
// textures
const mat=prim.getMaterial(); const save=(t,nm)=>{ if(t&&texPrefix){fs.writeFileSync(texPrefix+'-'+nm+'.ktx2',t.getImage());} return t?1:0;};
const has=[save(mat.getBaseColorTexture(),'color'),save(mat.getNormalTexture(),'normal'),save(mat.getMetallicRoughnessTexture(),'mr')];
const bc=mat.getBaseColorFactor(), rf=mat.getRoughnessFactor(), mf=mat.getMetallicFactor();
// bind-pose bounds (positions after skinning at rest = node scale lives in IBM, so transform by inverse(ibm[j0])... report raw)
console.log(JSON.stringify({file:inp.split('/').pop(),verts:n,tris:I.length/3,nodes:nodes.length,joints:joints.length,color:!!col,tex:has,baseColor:bc,rough:rf,metal:mf,anims:anims.map(a=>a.getName()),
  uv0:[V[6],V[7]],uvMid:[V[(n>>1)*FPV+6],V[(n>>1)*FPV+7]],ext:root.listExtensionsUsed().map(e=>e.extensionName)}));
