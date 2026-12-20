import { useTranslation } from 'react-i18next'
import { Bar, BarChart, CartesianGrid, Legend, Line, LineChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import { inr } from './Records.jsx'

export default function TrendChart({ title, data, series, line, monetary }) {
  const { t } = useTranslation()
  const Component = line ? LineChart : BarChart
  const colors = ['#2563eb', '#16a34a']
  return <section className="panel chart-card">
    <h2>{t(title)}</h2>
    <ResponsiveContainer width="100%" height={230}>
      <Component data={data}>
        <CartesianGrid stroke="#e2e8f0" vertical={false} />
        <XAxis dataKey="month" /><YAxis width={56} allowDecimals={monetary} />
        <Tooltip formatter={(value) => monetary ? inr(value) : value} /><Legend />
        {series.map((key, index) => line
          ? <Line dataKey={key} key={key} name={t(key)} stroke={colors[index]} type="monotone" />
          : <Bar dataKey={key} key={key} name={t(key)} fill={colors[index]} />)}
      </Component>
    </ResponsiveContainer>
  </section>
}
