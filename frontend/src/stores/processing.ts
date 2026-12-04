import { ref } from 'vue'
import { defineStore } from 'pinia'
import {
  createRun,
  fetchProfileVersion,
  fetchProfiles,
  fetchRun,
  isTerminal,
  type ApiProcessingProfile,
  type ApiProfileVersion,
  type ApiRun,
} from '@/api/processing'

export const useProcessingStore = defineStore('processing', () => {
  const profiles = ref<ApiProcessingProfile[]>([])
  const loadingProfiles = ref(false)
  const version = ref<ApiProfileVersion | null>(null)
  const loadingVersion = ref(false)
  const run = ref<ApiRun | null>(null)
  const submitting = ref(false)

  async function loadProfiles(): Promise<void> {
    loadingProfiles.value = true
    try {
      profiles.value = await fetchProfiles()
    } finally {
      loadingProfiles.value = false
    }
  }

  async function loadVersion(code: string, revision: number): Promise<ApiProfileVersion> {
    loadingVersion.value = true
    try {
      const loaded = await fetchProfileVersion(code, revision)
      version.value = loaded
      return loaded
    } finally {
      loadingVersion.value = false
    }
  }

  async function submit(
    fileIds: string[],
    profileCode: string,
    revision: number,
  ): Promise<ApiRun> {
    submitting.value = true
    try {
      run.value = await createRun({ profileCode, revision, fileIds })
      return run.value
    } finally {
      submitting.value = false
    }
  }

  async function refresh(): Promise<ApiRun | null> {
    if (!run.value) {
      return null
    }
    run.value = await fetchRun(run.value.id)
    return run.value
  }

  function isFinished(): boolean {
    return run.value !== null && isTerminal(run.value.status)
  }

  function reset(): void {
    run.value = null
    version.value = null
  }

  return {
    profiles,
    loadingProfiles,
    version,
    loadingVersion,
    run,
    submitting,
    loadProfiles,
    loadVersion,
    submit,
    refresh,
    isFinished,
    reset,
  }
})
