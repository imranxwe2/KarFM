(() => {
  "use strict";
  const $ = id => document.getElementById(id);
  const speeds = [0, 30, 60, 90, 120];
  const boosts = [0, 5, 12, 20, 28];
  const ceiling = 85;
  const svg = $("plot");
  const ns = "http://www.w3.org/2000/svg";
  const el = (tag, attrs, text) => {
    const node = document.createElementNS(ns, tag);
    Object.entries(attrs).forEach(([key, value]) => node.setAttribute(key, value));
    if (text !== undefined) node.textContent = text;
    svg.appendChild(node);
    return node;
  };
  const boostAt = speed => {
    for (let i = 1; i < speeds.length; i++) {
      if (speed <= speeds[i]) return boosts[i-1] + (boosts[i] - boosts[i-1]) * (speed - speeds[i-1]) / 30;
    }
    return boosts[4];
  };
  const output = (speed, base, automatic) => base === 0 ? 0 :
    Math.min(Math.max(base, ceiling), base + (automatic ? Math.round(boostAt(speed)) : 0));
  const x = speed => 42 + speed / 120 * 535;
  const y = value => 174 - value / 100 * 152;
  const draw = () => {
    const speed = Number($("speed").value), base = Number($("base").value), auto = $("auto").checked;
    const current = output(speed, base, auto);
    $("speedRead").textContent = speed;
    $("speedLabel").textContent = speed + " km/h";
    $("baseLabel").textContent = base + "%";
    $("outputRead").textContent = current;
    $("boostRead").textContent = "+" + (auto ? Math.round(boostAt(speed)) : 0) + "% speed boost · ceiling " + ceiling + "%";
    svg.replaceChildren();
    for (let v = 0; v <= 100; v += 25) {
      el("line", {x1:42,y1:y(v),x2:577,y2:y(v),stroke:"#49305d","stroke-width":1});
      el("text", {x:35,y:y(v)+4,fill:"#c4b3d8","font-size":11,"text-anchor":"end"}, v + "%");
    }
    speeds.forEach(s => {
      el("line", {x1:x(s),y1:22,x2:x(s),y2:174,stroke:"#352348","stroke-width":1});
      el("text", {x:x(s),y:194,fill:"#c4b3d8","font-size":11,"text-anchor":"middle"}, s);
    });
    const pts = speeds.map(s => x(s) + "," + y(output(s, base, auto)));
    el("polygon", {points:pts.join(" ") + " 577,174 42,174",fill:"#ff4fa3","fill-opacity":.15});
    el("polyline", {points:pts.join(" "),fill:"none",stroke:"#45f3e5","stroke-width":3,"stroke-linejoin":"round"});
    el("line", {x1:x(speed),y1:y(current),x2:x(speed),y2:174,stroke:"#ff4fa3","stroke-dasharray":"4 4"});
    el("circle", {cx:x(speed),cy:y(current),r:6,fill:"#ff4fa3",stroke:"#fff1ff","stroke-width":2});
  };
  ["speed","base","auto"].forEach(id => $(id).addEventListener("input", draw));
  $("reset").addEventListener("click", () => {
    $("speed").value = 60; $("base").value = 50; $("auto").checked = true; draw();
  });
  draw();
})();
