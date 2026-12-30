import { useEffect, useRef, type InputHTMLAttributes } from 'react';

/**
 * A date field that can be typed into. A controlled field loses the digits being typed when its
 * value arrives late, such as from the page address, so this one is only overwritten while idle.
 */
export function DayInput({
  value,
  onChange,
  ...props
}: Omit<InputHTMLAttributes<HTMLInputElement>, 'value' | 'onChange' | 'type'> & {
  value: string;
  onChange: (day: string) => void;
}) {
  const input = useRef<HTMLInputElement>(null);
  useEffect(() => {
    if (input.current && document.activeElement !== input.current) {
      input.current.value = value;
    }
  }, [value]);
  return (
    <input
      {...props}
      ref={input}
      type="date"
      defaultValue={value}
      onChange={(event) => {
        // A year still being typed reads as 0002, 0020 and so on.
        if (event.target.value >= '2000') {
          onChange(event.target.value);
        }
      }}
      onBlur={(event) => {
        event.target.value = value;
      }}
    />
  );
}
