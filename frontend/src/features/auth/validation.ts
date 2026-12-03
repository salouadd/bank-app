import { z } from 'zod'

const passwordSchema = z
  .string()
  .min(8, 'Le mot de passe doit comporter au moins 8 caractères.')
  .max(72, 'Le mot de passe ne peut pas dépasser 72 caractères.')

export const loginSchema = z.object({
  email: z
    .string()
    .trim()
    .min(1, 'L’adresse e-mail est obligatoire.')
    .email('Adresse e-mail invalide.')
    .max(255),
  password: z.string().min(1, 'Le mot de passe est obligatoire.').max(72),
})

export const registerSchema = z.object({
  email: z
    .string()
    .trim()
    .min(1, 'L’adresse e-mail est obligatoire.')
    .email('Adresse e-mail invalide.')
    .max(255),
  password: passwordSchema,
  firstName: z.string().trim().min(1, 'Le prénom est obligatoire.').max(100),
  lastName: z.string().trim().min(1, 'Le nom est obligatoire.').max(100),
  dateOfBirth: z.iso.date().optional().or(z.literal('')),
  address: z.string().max(255).optional(),
  phoneNumber: z.string().max(30).optional(),
})

export type LoginFormValues = z.infer<typeof loginSchema>
export type RegisterFormValues = z.infer<typeof registerSchema>
