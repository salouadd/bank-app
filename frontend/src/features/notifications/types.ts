export type Notification = {
  id: string
  userId: string
  channel: 'EMAIL' | 'SMS' | 'PUSH'
  content: string
  status: 'PENDING' | 'SENT' | 'FAILED'
  createdAt: string
}
