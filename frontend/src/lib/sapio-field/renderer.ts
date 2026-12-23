import { Mesh, Program, Renderer, Triangle } from "ogl";
import { fragment, vertex } from "./shaders";

/** One bounded 30fps pass; static rendering for reduced motion. */
export function createSapioField(element: HTMLElement, onFailure: () => void) {
  const canvas = document.createElement("canvas");
  canvas.style.cssText = "width:100%;height:100%;display:block";
  canvas.dataset.footerField = "true";
  canvas.dataset.concept = "sapio-monochrome-field";
  let renderer: Renderer | undefined;
  let geometry: Triangle | undefined;
  let program: Program | undefined;
  let mesh: Mesh;
  let frame = 0;
  let disposed = false;
  let visible = false;
  let elapsed = 0;
  let last = 0;
  const interactionTarget = element.parentElement ?? element;
  const pointer: [number, number] = [0.5, 0.5];
  const target: [number, number] = [0.5, 0.5];
  const motion = matchMedia("(prefers-reduced-motion: reduce)");
  const uniforms = {
    uResolution: { value: [1, 1] },
    uMousePos: { value: pointer },
    uTrackMouse: { value: 1 },
    uPos: { value: [0.5, 0.5] },
    uScale: { value: 0.5 },
    uBrightness: { value: 0.6 },
    uDensity: { value: 0.73 },
    uTurbulence: { value: 0.55 },
    uFrequency: { value: 0.5 },
    uCoreColor: { value: [0.88, 0.88, 0.86] },
    uAccentColor: { value: [0.36, 0.36, 0.35] },
    uTime: { value: elapsed },
  };
  let resizeObserver: ResizeObserver | undefined;
  let observer: IntersectionObserver | undefined;

  function dispose() {
    if (disposed) return;
    disposed = true;
    cancelAnimationFrame(frame);
    resizeObserver?.disconnect();
    observer?.disconnect();
    document.removeEventListener("visibilitychange", sync);
    motion.removeEventListener("change", sync);
    interactionTarget.removeEventListener("pointermove", move);
    interactionTarget.removeEventListener("pointerleave", reset);
    canvas.removeEventListener("webglcontextlost", lost);
    geometry?.remove();
    if (renderer && program) {
      renderer.gl.deleteShader(program.vertexShader);
      renderer.gl.deleteShader(program.fragmentShader);
      program.remove();
    }
    renderer?.gl.getExtension("WEBGL_lose_context")?.loseContext();
    canvas.remove();
  }
  function fail() {
    dispose();
    onFailure();
  }
  function lost(event: Event) {
    event.preventDefault();
    fail();
  }
  function reset() {
    target[0] = target[1] = 0.5;
  }
  function move(event: PointerEvent) {
    if (motion.matches || event.pointerType !== "mouse") return;
    const rect = element.getBoundingClientRect();
    target[0] = (event.clientX - rect.left) / rect.width;
    target[1] = 1 - (event.clientY - rect.top) / rect.height;
  }
  function draw() {
    if (disposed || !renderer) return;
    // Unicorn's effect clock uses a 60Hz time base; retain the approved 0.28 speed.
    uniforms.uTime.value = elapsed * 60 * 0.28;
    try {
      renderer.render({ scene: mesh });
    } catch {
      fail();
    }
  }
  function tick(now: number) {
    if (disposed) return;
    frame = requestAnimationFrame(tick);
    if (last && now - last < 1000 / 30) return;
    const delta = last ? Math.min((now - last) / 1000, 0.1) : 0;
    last = now;
    elapsed += delta;
    const ease = 1 - Math.exp(-delta * 2);
    pointer[0] += (target[0] - pointer[0]) * ease;
    pointer[1] += (target[1] - pointer[1]) * ease;
    draw();
  }
  function sync() {
    cancelAnimationFrame(frame);
    last = 0;
    const playing = visible && !document.hidden && !motion.matches && !disposed;
    canvas.dataset.renderState = playing ? "running" : "paused";
    canvas.dataset.motion = motion.matches ? "reduced" : "full";
    uniforms.uTrackMouse.value = motion.matches ? 0 : 0.35;
    if (motion.matches) {
      reset();
      pointer[0] = pointer[1] = 0.5;
      draw();
    }
    if (playing) frame = requestAnimationFrame(tick);
  }
  function resize() {
    if (disposed || !renderer) return;
    const { width, height } = element.getBoundingClientRect();
    renderer.dpr = Math.min(devicePixelRatio || 1, width < 450 ? 1 : 1.25);
    renderer.setSize(width, height);
    canvas.style.width = canvas.style.height = "100%";
    uniforms.uResolution.value[0] = canvas.width;
    uniforms.uResolution.value[1] = canvas.height;
    draw();
  }
  try {
    renderer = new Renderer({
      canvas,
      webgl: 2,
      alpha: false,
      depth: false,
      antialias: false,
      powerPreference: "low-power",
      dpr: 1,
    });
    if (!renderer.isWebgl2) throw new Error("WebGL2 unavailable");
    const gl = renderer.gl;
    program = new Program(gl, {
      vertex,
      fragment,
      uniforms,
      depthTest: false,
      depthWrite: false,
      cullFace: false,
    });
    if (!gl.getProgramParameter(program.program, gl.LINK_STATUS))
      throw new Error("Footer field unavailable");
    geometry = new Triangle(gl);
    mesh = new Mesh(gl, { geometry, program });
    canvas.addEventListener("webglcontextlost", lost);
    element.appendChild(canvas);
    resize();
    resizeObserver = new ResizeObserver(resize);
    resizeObserver.observe(element);
    observer = new IntersectionObserver(([entry]) => {
      visible = entry?.isIntersecting ?? false;
      sync();
    });
    observer.observe(element);
    document.addEventListener("visibilitychange", sync);
    motion.addEventListener("change", sync);
    interactionTarget.addEventListener("pointermove", move, { passive: true });
    interactionTarget.addEventListener("pointerleave", reset);
    sync();
  } catch {
    fail();
  }
  return dispose;
}
