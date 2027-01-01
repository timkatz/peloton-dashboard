<script lang="ts">
  type Choice = { id: string; name: string };
  let { label, value, options, change }: {
    label: string; value: string; options: Choice[]; change: (id: string) => void;
  } = $props();
  const id = $props.id();
  let trigger: HTMLButtonElement;
  let menu: HTMLDivElement;
  let open = $state(false);
  let selected = $derived(options.findIndex(o => o.id === value));
  let title = $derived(options[selected]?.name ?? "Choose");

  function position() {
    const box = trigger.getBoundingClientRect();
    const above = box.top - 16, below = innerHeight - box.bottom - 16;
    const up = below < menu.scrollHeight && above > below;
    menu.style.transformOrigin = up ? "bottom right" : "top right";
    menu.style.maxHeight = Math.max(1, up ? above : below) + "px";
    menu.style.left = Math.max(10, Math.min(innerWidth - menu.offsetWidth - 10, box.right - menu.offsetWidth)) + "px";
    menu.style.top = (up ? box.top - menu.offsetHeight - 6 : box.bottom + 6) + "px";
  }
  function focus(index: number) {
    const item = menu.children[(index + options.length) % options.length] as HTMLElement;
    item?.focus({ preventScroll: true });
    item?.scrollIntoView({ block: "nearest" });
  }
  function show(index: number) {
    if (!options.length) return;
    menu.showPopover();
    position();
    focus(index);
  }
  function keys(e: KeyboardEvent, index: number) {
    const key = e.key;
    if (key === "Tab") { menu.hidePopover(); trigger.focus(); return; }
    if (key === "Escape") { menu.hidePopover(); trigger.focus(); }
    else if (key === "ArrowDown") focus(index + 1);
    else if (key === "ArrowUp") focus(index - 1);
    else if (key === "Home") focus(0);
    else if (key === "End") focus(options.length - 1);
    else if (key.length === 1 && key !== " ") {
      const match = options.findIndex(o => o.name.toLowerCase().startsWith(key.toLowerCase()));
      if (match !== -1) focus(match);
    } else return;
    e.preventDefault();
    e.stopPropagation();
  }
</script>

<svelte:window onresize={() => { if (open) position(); }} />
<button type="button" class="picker" bind:this={trigger} aria-label="{label}, {title}" aria-expanded={open}
  aria-haspopup="listbox" aria-controls={id} disabled={!options.length}
  onclick={() => open ? menu.hidePopover() : show(Math.max(0, selected))}
  onkeydown={e => { if (e.key === "ArrowDown" || e.key === "ArrowUp") { e.preventDefault(); show(Math.max(0, selected)); } }}>
  <span>{title}</span>
  <svg viewBox="0 0 16 16" width="16" height="16" aria-hidden="true"><path d="M4 6l4-4 4 4M4 10l4 4 4-4" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"/></svg>
</button>
<div bind:this={menu} {id} role="listbox" aria-label={label} popover="auto" onbeforetoggle={event => (open = event.newState === "open")}>
  {#each options as option, i (option.id)}
    <button type="button" role="option" tabindex="-1" aria-selected={i === selected}
      onkeydown={e => keys(e, i)} onclick={() => { menu.hidePopover(); trigger.focus(); change(option.id); }}>
      <span>{option.name}</span>{#if i === selected}<b aria-hidden="true">✓</b>{/if}
    </button>
  {/each}
</div>

<style>
  .picker, [role=option] { display: flex; align-items: center; justify-content: space-between; gap: 0.7rem; color: white; font: inherit; font-size: 1rem; min-height: max(44px, 2.65rem); padding: 0.5rem 0.85rem; border-radius: 0.8rem; }
  .picker { max-width: 60%; background: var(--fill, #ffffff18); box-shadow: inset 0 0 0 1px #ffffff0e; }
  .picker span { white-space: nowrap; text-overflow: ellipsis; overflow: hidden; }
  svg, b { flex-shrink: 0; color: #96d7ff; }
  [popover] { position: fixed; inset: auto; margin: 0; padding: 0.35rem; box-sizing: border-box; width: min(18rem, 100vw - 20px); overflow: auto; overscroll-behavior: contain; border: 1px solid #ffffff24; border-radius: 1.15rem; background: #20232bf7; backdrop-filter: blur(26px); box-shadow: 0 12px 42px #0007; }
  [popover]:popover-open { animation: open-menu 170ms var(--ease-out); }
  @keyframes open-menu { from { transform: scale(0.965); opacity: 0; } }
  .picker[aria-expanded=true] { box-shadow: inset 0 0 0 1px #96d7ff85; }
  [role=option] { background: transparent; width: 100%; text-align: left; overflow-wrap: anywhere; }
  [aria-selected=true] { background: #74baff24; }
  [role=option]:hover, [role=option]:active { background: #ffffff1c; }
  [role=option]:focus-visible { outline: 2px solid #96d7ff; outline-offset: -2px; }
</style>
