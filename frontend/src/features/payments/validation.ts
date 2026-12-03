import { z } from 'zod'
import { isValidIban } from './iban'

const amountSchema = z
  .string()
  .regex(/^\d+(?:[.,]\d{1,2})?$/, 'Saisissez un montant avec deux décimales maximum.')
  .refine(
    (amount) => Number(amount.replace(',', '.')) > 0,
    'Le montant doit être supérieur à zéro.',
  )

export const beneficiarySchema = z.object({
  name: z.string().trim().min(1, 'Le nom est obligatoire.').max(100),
  iban: z
    .string()
    .trim()
    .min(1, 'L’IBAN est obligatoire.')
    .max(42)
    .refine(
      (iban) => iban.length === 0 || isValidIban(iban),
      'IBAN invalide. Vérifiez le format et la clé.',
    ),
  bic: z.string().trim().max(11).optional(),
})

export const transferSchema = z
  .object({
    type: z.enum(['INTERNAL', 'SEPA', 'INSTANT']),
    sourceIban: z.string().min(1, 'Sélectionnez un compte à débiter.'),
    destinationIban: z.string().optional(),
    beneficiaryId: z.string().optional(),
    amount: amountSchema,
    reference: z.string().max(140, 'La référence ne peut pas dépasser 140 caractères.').optional(),
  })
  .superRefine((transfer, context) => {
    if (transfer.type === 'INTERNAL' && !transfer.destinationIban) {
      context.addIssue({
        code: 'custom',
        message: 'Saisissez l’IBAN du compte bénéficiaire.',
        path: ['destinationIban'],
      })
    }
    if (
      transfer.type === 'INTERNAL' &&
      transfer.destinationIban &&
      !isValidIban(transfer.destinationIban)
    ) {
      context.addIssue({
        code: 'custom',
        message: 'IBAN invalide. Vérifiez le format et la clé.',
        path: ['destinationIban'],
      })
    }
    if (transfer.type !== 'INTERNAL' && !transfer.beneficiaryId) {
      context.addIssue({
        code: 'custom',
        message: 'Sélectionnez un bénéficiaire.',
        path: ['beneficiaryId'],
      })
    }
    const maximum = transfer.type === 'SEPA' ? 10_000 : transfer.type === 'INSTANT' ? 5_000 : null
    if (maximum && Number(transfer.amount.replace(',', '.')) > maximum) {
      context.addIssue({
        code: 'custom',
        message: `Le plafond de ce virement est de ${maximum.toLocaleString('fr-FR')} €.`,
        path: ['amount'],
      })
    }
  })
  .transform((transfer) => ({
    ...transfer,
    amount: Number(transfer.amount.replace(',', '.')),
    reference: transfer.reference?.trim() || undefined,
  }))

export type BeneficiaryFormValues = z.input<typeof beneficiarySchema>
export type TransferFormValues = z.input<typeof transferSchema>
export type TransferFormOutput = z.output<typeof transferSchema>
