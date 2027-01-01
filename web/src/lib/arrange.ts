// Keep native horizontal scrolling until a stationary hold wins the gesture.
// Only commit at release, never on pointercancel or when the app loses focus.
type Options = {
  ids: string[];
  disabled: boolean;
  editing: boolean;
  dock: boolean;
  edit: () => void;
  move: (from:string,to:string) => void;
};

export function arrange(row: HTMLElement, options: Options) {
  let tile: HTMLElement | undefined;
  let target: HTMLElement | undefined;
  let pointer = -1, x = 0, y = 0, cursor = 0, scroll = 0, frame = 0;
  let timer: ReturnType<typeof setTimeout>;
  let held = false, suppress = false;
  const children = () => Array.from(row.children).slice(0, options.ids.length) as HTMLElement[];
  function clear() {
    clearTimeout(timer);
    cancelAnimationFrame(frame);
    tile?.style.removeProperty("transform");
    tile?.classList.remove("lift");
    target?.classList.remove("drop");
    row.classList.remove("moving");
    held = false;
    tile = target = undefined;
    pointer = -1;
  }
  function render() {
    if (!tile || !held) return;
    const bounds = row.getBoundingClientRect();
    if (Math.abs(cursor-x) > 12) row.scrollLeft += cursor < bounds.left + 45 ? -9 : cursor > bounds.right - 45 ? 9 : 0;
    tile.style.transform = "translateX(" + (cursor-x + row.scrollLeft-scroll) + "px) scale(1.025)";
    target?.classList.remove("drop");
    target = children().find(el => {
      if (el === tile) return false;
      const r = el.getBoundingClientRect();
      return cursor >= r.left && cursor <= r.right;
    });
    target?.classList.add("drop");
    frame = requestAnimationFrame(render);
  }
  function down(e:PointerEvent) {
    if (!e.isPrimary || e.button !== 0 || options.disabled) return;
    clear();
    suppress = false;
    tile = children().find(el => el.contains(e.target as Node));
    if (!tile) return;
    pointer = e.pointerId;
    x = cursor = e.clientX;
    y = e.clientY;
    scroll = row.scrollLeft;
    timer = setTimeout(liftTile,480);

  }
  function liftTile() {
    if (!tile) return;
    held = suppress = true;
    row.setPointerCapture(pointer);
    options.edit();
    row.classList.add("moving");
    tile.classList.add("lift");
    render();
  }
  function move(e:PointerEvent) {
    if (e.pointerId !== pointer) return;
    cursor = e.clientX;
    if (!held && options.editing && Math.abs(cursor-x)>8) {
      clearTimeout(timer);
      liftTile();
    }
    if (!held && Math.hypot(cursor-x,e.clientY-y)>10) { suppress = true; clear(); }
  }
  function up(e:PointerEvent) {
    if (pointer !== e.pointerId) return;
    const items = children();
    const from = tile && options.ids[items.indexOf(tile)];
    const to = target && options.ids[items.indexOf(target)];
    clear();
    if (from && to) options.move(from,to);
  }
  function click(e:MouseEvent) {
    if ((suppress && e.detail) || (options.editing && !options.dock)) { e.preventDefault(); e.stopImmediatePropagation(); suppress = false; }
  }
  const touch = (e:TouchEvent) => { if (held && e.cancelable) e.preventDefault(); };
  const menu = (e:Event) => e.preventDefault();
  row.addEventListener("pointerdown", down);
  row.addEventListener("touchmove",touch,{passive:false});
  row.addEventListener("contextmenu",menu);
  row.addEventListener("click",click,true);
  window.addEventListener("pointermove",move);
  window.addEventListener("pointerup",up);
  window.addEventListener("pointercancel",clear);
  window.addEventListener("blur",clear);
  return {
    update(next:Options) {
      if (next.disabled || next.ids.join() !== options.ids.join()) clear();
      options = next;
    },
    destroy() {
      clear();
      row.removeEventListener("pointerdown", down);
      row.removeEventListener("touchmove",touch);
      row.removeEventListener("contextmenu",menu);
      row.removeEventListener("click",click,true);
      window.removeEventListener("pointermove",move);
      window.removeEventListener("pointerup",up);
      window.removeEventListener("pointercancel",clear);
      window.removeEventListener("blur",clear);
    }
  };
}
