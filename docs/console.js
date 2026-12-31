(() => {
  "use strict";
  const $ = id => document.getElementById(id);
  const speeds = [0, 25, 55, 100, 120], points = [0, 20, 50, 95, 100];
  const intensity = s => {
    for (let i = 1; i < speeds.length; i++) {
      if (s <= speeds[i]) return points[i-1] + (points[i]-points[i-1]) *
        (s-speeds[i-1])/(speeds[i]-speeds[i-1]);
    }
    return 100;
  };
  const gain = s => s <= 100 ? 85 + .05*s : 90 + .5*(Math.min(120,s)-100);
  const svg = $("plot"), ns = "http://www.w3.org/2000/svg";
  const el = (tag, attrs, text) => {
    const node = document.createElementNS(ns, tag);
    Object.entries(attrs).forEach(([k,v]) => node.setAttribute(k,v));
    if (text !== undefined) node.textContent = text;
    svg.appendChild(node);
  };
  const x = s => 42 + s/120*535, y = v => 174-v/100*152;
  function draw() {
    const s = Number($("speed").value), base = Number($("base").value), on = $("auto").checked;
    const g = on ? gain(s) : 100, v = on ? intensity(s) : 0;
    $("speedRead").textContent = s;
    $("speedLabel").textContent = s+" km/h";
    $("baseLabel").textContent = base+"%";
    $("outputRead").textContent = Math.round(base*g/100);
    $("intensityRead").textContent = Math.round(v);
    $("boostRead").textContent = "Relative gain "+Math.round(g)+"% · intensity "+Math.round(v)+"% · capped at 120 km/h";
    svg.replaceChildren();
    for (let n=0;n<=100;n+=25) {
      el("line",{x1:42,y1:y(n),x2:577,y2:y(n),stroke:"#49305d"});
      el("text",{x:35,y:y(n)+4,fill:"#c4b3d8","font-size":11,"text-anchor":"end"},n+"%");
    }
    for (let n=0;n<=120;n+=5) {
      el("line",{x1:x(n),y1:22,x2:x(n),y2:174,stroke:"#352348"});
      if(n%30===0) el("text",{x:x(n),y:194,fill:"#c4b3d8","font-size":11,"text-anchor":"middle"},n);
    }
    const plot = (fn,color) => el("polyline", {
      points:Array.from({length:121},(_,n)=>x(n)+","+y(fn(n))).join(" "),
      fill:"none",stroke:color,"stroke-width":3,"stroke-linejoin":"round"
    });
    plot(n=>on ? intensity(n) : 0,"#45f3e5");
    plot(n=>on ? gain(n) : 100,"#ff4fa3");
    el("line",{x1:x(s),y1:22,x2:x(s),y2:174,stroke:"#fff1ff","stroke-dasharray":"4 4"});
    el("circle",{cx:x(s),cy:y(v),r:5,fill:"#45f3e5"});
    el("circle",{cx:x(s),cy:y(g),r:5,fill:"#ff4fa3"});
  }
  ["speed","base","auto"].forEach(id=>$(id).addEventListener("input",draw));
  $("reset").addEventListener("click",()=>{
    $("speed").value=60; $("base").value=50; $("auto").checked=true; draw();
  });
  draw();
})();
