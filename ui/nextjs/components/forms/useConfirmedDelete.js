'use client';
import { useRef } from 'react';
import { unstable_rethrow, useRouter } from 'next/navigation';
import { useConfirm, useToast, flash } from '../feedback/Feedback';
import useMounted from '@/lib/use-mounted';
import { DELETE_FAILED_DETAIL } from '@/lib/messages';

/**
 * Asks for confirmation, runs a delete Server Action once and reports the result. With a destination it
 * navigates there and shows the success message on that screen.
 * @returns {(options: { title: string, text: string, confirmLabel: string,
 *   remove: () => Promise<import('@/lib/api.server').ActionResult<undefined>>, onDone?: () => unknown }) => void}
 */
export default function useConfirmedDelete({ destination, successDetail }) {
  const confirm = useConfirm();
  const toast = useToast();
  const router = useRouter();
  const pending = useRef(false);
  const mounted = useMounted();

  return ({ title, text, confirmLabel, remove, onDone }) => {
    if (pending.current) return;
    confirm({
      title,
      text,
      confirmLabel,
      onConfirm: async () => {
        if (pending.current) return;
        pending.current = true;
        try {
          const result = await remove();
          if (!mounted.current) return;
          if (!result.ok) {
            toast(result.detail, 'err');
            return;
          }
          await onDone?.();
          if (!mounted.current) return;
          if (destination) {
            flash(successDetail);
            router.push(destination);
          } else {
            toast(successDetail);
          }
          router.refresh();
        } catch (error) {
          unstable_rethrow(error);
          if (mounted.current) toast(DELETE_FAILED_DETAIL, 'err');
        } finally {
          pending.current = false;
        }
      },
    });
  };
}
