import { expect, test } from '@playwright/test'

test('shell 登录与微应用加载', async ({ page }) => {
  const errors = []
  page.on('console', (msg) => {
    if (msg.type() === 'error') errors.push(msg.text())
  })
  page.on('pageerror', (err) => errors.push(String(err)))

  await page.goto('/')
  await expect(page).toHaveURL(/\/login/)
  await page.getByPlaceholder('请输入用户名').fill('admin')
  await page.getByPlaceholder('请输入密码').fill('admin123')
  await page.getByRole('button', { name: /进入智能中枢/ }).click()
  await expect(page).toHaveURL(/\/home/, { timeout: 20000 })
  await expect(page.getByText('六大能力域')).toBeVisible()
  await page.screenshot({ path: '../.artifacts/web/home.png', fullPage: true })

  await page.goto('/system/user')
  await expect(page.getByRole('heading', { name: '用户管理' })).toBeVisible({ timeout: 20000 })
  await page.screenshot({ path: '../.artifacts/web/system-user.png', fullPage: true })

  await page.goto('/system/micro-app')
  await expect(page.getByRole('heading', { name: '微服务管理' })).toBeVisible({ timeout: 20000 })
  await page.screenshot({ path: '../.artifacts/web/micro-app.png', fullPage: true })

  expect(errors).toEqual([])
})
