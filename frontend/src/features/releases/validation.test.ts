import { describe, expect, it } from 'vitest'
import { apkFileName } from './api'
import { MAX_APK_BYTES, validateApkFile, validateReleaseNotes } from './validation'

function fakeFile(name: string, size: number): File {
  const file = new File(['x'], name)
  Object.defineProperty(file, 'size', { value: size })
  return file
}

describe('APK upload validation', () => {
  it('accepts an APK within the size limit', () => {
    expect(validateApkFile(fakeFile('app-release.APK', 1024))).toBeUndefined()
    expect(validateApkFile(fakeFile('app.apk', MAX_APK_BYTES))).toBeUndefined()
  })

  it('rejects missing, empty, oversized or non-APK files', () => {
    expect(validateApkFile(null)).toMatch(/Choisissez/)
    expect(validateApkFile(fakeFile('app.apk', 0))).toMatch(/vide/)
    expect(validateApkFile(fakeFile('app.apk', MAX_APK_BYTES + 1))).toMatch(/150 Mo/)
    expect(validateApkFile(fakeFile('app.apk.exe', 10))).toMatch(/\.apk/)
  })

  it('limits release notes to 5000 characters', () => {
    expect(validateReleaseNotes('a'.repeat(5000))).toBeUndefined()
    expect(validateReleaseNotes('a'.repeat(5001))).toMatch(/5000/)
  })
})

describe('downloaded file name', () => {
  it('uses the version name only when it is safe', () => {
    expect(apkFileName('1.4.0-beta+2')).toBe('neobank-1.4.0-beta+2.apk')
    expect(apkFileName('../../evil')).toBe('neobank.apk')
    expect(apkFileName('')).toBe('neobank.apk')
  })
})
