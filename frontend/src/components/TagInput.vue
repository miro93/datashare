<template>
  <div class="ds-tags">
    <label class="ds-tags__label" :for="inputId">{{ label }}</label>
    <div class="ds-tags__field" :class="{ 'ds-tags__field--disabled': disabled }">
      <!-- display: contents retire la sémantique de liste dans certains navigateurs : role="list" la rétablit. -->
      <ul v-if="model.length" class="ds-tags__list" role="list">
        <li v-for="tag in model" :key="tag" class="ds-tags__chip">
          <span class="ds-tags__name">{{ tag }}</span>
          <button
            type="button"
            class="ds-tags__remove ds-focusable"
            :aria-label="`Retirer le tag ${tag}`"
            :disabled="disabled"
            @click="remove(tag)"
          >
            <span aria-hidden="true">×</span>
          </button>
        </li>
      </ul>
      <input
        :id="inputId"
        v-model="draft"
        class="ds-tags__input"
        type="text"
        autocomplete="off"
        :disabled="disabled"
        :aria-invalid="error ? 'true' : undefined"
        :aria-describedby="error ? errorId : undefined"
        @keydown="onKeydown"
        @input="onInput"
      />
    </div>
    <p v-if="error" :id="errorId" class="ds-tags__error" role="alert">{{ error }}</p>
  </div>
</template>

<script setup lang="ts">
import { ref, useId } from 'vue';

import { addTag } from '@/utils/tags';

defineProps<{ label: string; disabled?: boolean }>();
const model = defineModel<string[]>({ default: () => [] });

const inputId = useId();
const errorId = useId();
const draft = ref('');
const error = ref('');

/** Valide le texte tapé. Renvoie false (et affiche l'erreur) s'il est refusé ; un champ vide est valide. */
function commitPending(): boolean {
  const result = addTag(model.value, draft.value);
  if (result.error) {
    error.value = result.error;
    return false;
  }
  error.value = '';
  if (result.tags !== model.value) model.value = result.tags;
  draft.value = '';
  return true;
}

function remove(tag: string): void {
  error.value = '';
  model.value = model.value.filter((t) => t !== tag);
}

/**
 * La virgule sépare les tags. Elle est traitée ici plutôt qu'au clavier : les claviers Android envoient
 * un keydown « Unidentified », et un texte collé peut en contenir plusieurs. Chaque tag complet est
 * ajouté ; au premier refusé, on s'arrête et le reste du texte, ce tag compris, reste dans le champ.
 */
function onInput(event: Event): void {
  error.value = '';
  const value = (event.target as HTMLInputElement).value;
  if (!value.includes(',')) return;
  const parts = value.split(',');
  let rest = parts.pop() ?? '';
  let tags = model.value;
  for (const [index, part] of parts.entries()) {
    const result = addTag(tags, part);
    if (result.error) {
      error.value = result.error;
      rest = [...parts.slice(index), rest].join(',');
      break;
    }
    tags = result.tags;
  }
  if (tags !== model.value) model.value = tags;
  draft.value = rest;
}

function onKeydown(event: KeyboardEvent): void {
  // Entrée qui valide un mot en cours de composition (clavier japonais, chinois…) : pas un tag.
  if (event.isComposing) return;
  if (event.key === 'Enter') {
    // Entrée ne doit pas envoyer un éventuel formulaire parent.
    event.preventDefault();
    commitPending();
  } else if (event.key === 'Backspace' && draft.value === '' && model.value.length) {
    error.value = '';
    model.value = model.value.slice(0, -1);
  }
}

defineExpose({ commitPending });
</script>

<style scoped>
.ds-tags {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.ds-tags__label {
  font-size: 14px;
  line-height: 20px;
  color: var(--ds-ink);
}

.ds-tags__field {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  padding: 6px 8px;
  background: #fff;
  border: 1px solid #d9d4cf;
  border-radius: 8px;
}

.ds-tags__field:focus-within {
  border-color: rgba(205, 94, 20, 0.8);
}

.ds-tags__field--disabled {
  opacity: 0.6;
}

.ds-tags__list {
  display: contents;
  margin: 0;
  padding: 0;
  list-style: none;
}

.ds-tags__chip {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  max-width: 100%;
  padding: 2px 4px 2px 10px;
  font-size: 13px;
  line-height: 16px;
  color: #a45c1b;
  background: rgba(255, 129, 45, 0.06);
  border: 1px solid rgba(205, 94, 20, 0.5);
  border-radius: 999px;
}

.ds-tags__name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.ds-tags__remove {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 20px;
  height: 20px;
  padding: 0;
  font: inherit;
  line-height: 1;
  color: inherit;
  background: none;
  border: 0;
  border-radius: 50%;
  cursor: pointer;
}

.ds-tags__input {
  flex: 1 1 80px;
  min-width: 80px;
  padding: 4px 0;
  font: inherit;
  font-size: 14px;
  color: var(--ds-ink);
  background: none;
  border: 0;
  outline: none;
}

.ds-tags__error {
  margin: 0;
  font-size: 12px;
  line-height: 16px;
  color: #ec221f;
}
</style>
